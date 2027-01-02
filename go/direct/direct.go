// Package direct carries packets around both VPNs, for the apps that use Tailscale but
// not Surfshark: Android hands over their packets all the same, and a packet cannot be
// put back on the network as it is. Their TCP and UDP connections end here, in a
// userspace network stack, and go on from sockets that bypass the VPN.
package direct

import (
	"context"
	"fmt"
	"io"
	"net"
	"net/netip"
	"time"

	"gvisor.dev/gvisor/pkg/buffer"
	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
	"gvisor.dev/gvisor/pkg/tcpip/header"
	"gvisor.dev/gvisor/pkg/tcpip/link/channel"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv4"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv6"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"gvisor.dev/gvisor/pkg/tcpip/transport/tcp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/udp"
	"gvisor.dev/gvisor/pkg/waiter"
)

const (
	nic         = 1
	dialTimeout = 30 * time.Second
	udpIdle     = 2 * time.Minute
)

type Dial func(ctx context.Context, network, address string) (net.Conn, error)

type Forwarder struct {
	ctx    context.Context
	cancel context.CancelFunc
	link   *channel.Endpoint
	stack  *stack.Stack
	dial   Dial
}

// New starts a Forwarder. dial opens the connections outside the VPN; write gets the
// packets for the apps.
func New(mtu uint32, dial Dial, write func(pkt []byte)) (*Forwarder, error) {
	s := stack.New(stack.Options{
		NetworkProtocols:   []stack.NetworkProtocolFactory{ipv4.NewProtocol, ipv6.NewProtocol},
		TransportProtocols: []stack.TransportProtocolFactory{tcp.NewProtocol, udp.NewProtocol},
	})
	f := &Forwarder{link: channel.New(2048, mtu, ""), stack: s, dial: dial}
	f.ctx, f.cancel = context.WithCancel(context.Background())
	sack, recovery := tcpip.TCPSACKEnabled(true), tcpip.TCPRecovery(0) // no RACK, like Tailscale's own stack
	for _, o := range []tcpip.SettableTransportProtocolOption{&sack, &recovery} {
		if err := s.SetTransportProtocolOption(tcp.ProtocolNumber, o); err != nil {
			return nil, fmt.Errorf("direct: %v", err)
		}
	}
	if err := s.CreateNIC(nic, f.link); err != nil {
		return nil, fmt.Errorf("direct: %v", err)
	}
	// it answers in the name of every address the apps connect to
	s.SetPromiscuousMode(nic, true)
	s.SetSpoofing(nic, true)
	s.SetRouteTable([]tcpip.Route{{Destination: header.IPv4EmptySubnet, NIC: nic}, {Destination: header.IPv6EmptySubnet, NIC: nic}})
	s.SetTransportProtocolHandler(tcp.ProtocolNumber, tcp.NewForwarder(s, 0, 1024, f.tcp).HandlePacket)
	s.SetTransportProtocolHandler(udp.ProtocolNumber, udp.NewForwarder(s, f.udp).HandlePacket)
	go func() {
		for {
			pkt := f.link.ReadContext(f.ctx)
			if pkt == nil {
				return
			}
			v := pkt.ToView()
			pkt.DecRef()
			write(v.AsSlice())
			v.Release()
		}
	}()
	return f, nil
}

// Inject takes a packet sent by an app.
func (f *Forwarder) Inject(pkt []byte) {
	proto := header.IPv4ProtocolNumber
	if header.IPVersion(pkt) == 6 {
		proto = header.IPv6ProtocolNumber
	}
	p := stack.NewPacketBuffer(stack.PacketBufferOptions{Payload: buffer.MakeWithData(pkt)})
	f.link.InjectInbound(proto, p)
	p.DecRef()
}

// Close ends every connection.
func (f *Forwarder) Close() {
	f.cancel()
	f.stack.Close()
	f.link.Close()
}

// target is the address the app connects to: to the stack, its own.
func target(id stack.TransportEndpointID) string {
	ip, _ := netip.AddrFromSlice(id.LocalAddress.AsSlice())
	return netip.AddrPortFrom(ip, id.LocalPort).String()
}

func (f *Forwarder) tcp(r *tcp.ForwarderRequest) {
	ctx, cancel := context.WithTimeout(f.ctx, dialTimeout)
	defer cancel()
	// first the real connection, so the app learns if it is refused
	remote, err := f.dial(ctx, "tcp", target(r.ID()))
	if err != nil {
		r.Complete(true)
		return
	}
	defer remote.Close()
	var wq waiter.Queue
	ep, terr := r.CreateEndpoint(&wq)
	r.Complete(terr != nil)
	if terr != nil {
		return
	}
	app := gonet.NewTCPConn(&wq, ep)
	defer app.Close()
	stop := context.AfterFunc(f.ctx, func() { remote.Close(); app.Close() })
	defer stop()

	done := make(chan struct{})
	go func() {
		defer close(done)
		pipe(remote, app)
	}()
	pipe(app, remote)
	<-done
}

// pipe copies one direction. An end of data is passed on and leaves the other direction open; an error ends both.
func pipe(dst, src net.Conn) {
	_, err := io.Copy(dst, src)
	if c, ok := dst.(interface{ CloseWrite() error }); ok && err == nil {
		c.CloseWrite()
		return
	}
	dst.Close()
	src.Close()
}

// shortcut: one socket for each address an app's UDP port talks to, so peer-to-peer calls find a
// symmetric NAT and go through their relays; share the socket by source port if that is not enough.
func (f *Forwarder) udp(r *udp.ForwarderRequest) bool {
	var wq waiter.Queue
	ep, err := r.CreateEndpoint(&wq)
	if err != nil {
		return true
	}
	app := gonet.NewUDPConn(&wq, ep)
	go func() {
		defer app.Close()
		ctx, cancel := context.WithTimeout(f.ctx, dialTimeout)
		defer cancel()
		remote, err := f.dial(ctx, "udp", target(r.ID()))
		if err != nil {
			return
		}
		defer remote.Close()
		end := func() { remote.Close(); app.Close() }
		stop := context.AfterFunc(f.ctx, end)
		defer stop()
		idle := time.AfterFunc(udpIdle, end)
		defer idle.Stop()
		relay := func(dst, src net.Conn) {
			defer end()
			b := make([]byte, 65535)
			for {
				n, err := src.Read(b)
				if err != nil {
					return
				}
				idle.Reset(udpIdle)
				if _, err := dst.Write(b[:n]); err != nil {
					return
				}
			}
		}
		go relay(remote, app)
		relay(app, remote)
	}()
	return true
}
