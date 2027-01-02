package direct

import (
	"bytes"
	"context"
	"io"
	"net"
	"net/netip"
	"testing"
	"time"

	"gvisor.dev/gvisor/pkg/buffer"
	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
	"gvisor.dev/gvisor/pkg/tcpip/header"
	"gvisor.dev/gvisor/pkg/tcpip/link/channel"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv4"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"gvisor.dev/gvisor/pkg/tcpip/transport/tcp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/udp"
)

func full(s string) tcpip.FullAddress {
	a := netip.MustParseAddrPort(s)
	return tcpip.FullAddress{NIC: nic, Addr: tcpip.AddrFromSlice(a.Addr().AsSlice()), Port: a.Port()}
}

// phone is the other end: the stack of a device at 100.64.0.1 whose packets go to the Forwarder.
func phone(t *testing.T, dial Dial) (*stack.Stack, *Forwarder) {
	s := stack.New(stack.Options{
		NetworkProtocols:   []stack.NetworkProtocolFactory{ipv4.NewProtocol},
		TransportProtocols: []stack.TransportProtocolFactory{tcp.NewProtocol, udp.NewProtocol},
	})
	link := channel.New(2048, 1280, "")
	if err := s.CreateNIC(nic, link); err != nil {
		t.Fatal(err)
	}
	s.AddProtocolAddress(nic, tcpip.ProtocolAddress{Protocol: ipv4.ProtocolNumber, AddressWithPrefix: full("100.64.0.1:0").Addr.WithPrefix()}, stack.AddressProperties{})
	s.SetRouteTable([]tcpip.Route{{Destination: header.IPv4EmptySubnet, NIC: nic}})
	f, err := New(1280, dial, func(pkt []byte) {
		p := stack.NewPacketBuffer(stack.PacketBufferOptions{Payload: buffer.MakeWithData(pkt)})
		link.InjectInbound(header.IPv4ProtocolNumber, p)
		p.DecRef()
	})
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithCancel(context.Background())
	t.Cleanup(func() { cancel(); f.Close(); s.Close() })
	go func() {
		for p := link.ReadContext(ctx); p != nil; p = link.ReadContext(ctx) {
			f.Inject(p.ToView().AsSlice())
			p.DecRef()
		}
	}()
	return s, f
}

func TestTCP(t *testing.T) {
	server, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer server.Close()
	go func() {
		for {
			c, err := server.Accept()
			if err != nil {
				return
			}
			go func() { // answers only once the app has finished sending
				b, _ := io.ReadAll(c)
				c.Write(b)
				c.Close()
			}()
		}
	}()
	s, f := phone(t, func(ctx context.Context, network, address string) (net.Conn, error) {
		if address != "1.1.1.1:443" {
			return nil, io.ErrUnexpectedEOF
		}
		return new(net.Dialer).DialContext(ctx, network, server.Addr().String())
	})
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()

	c, err := gonet.DialContextTCP(ctx, s, full("1.1.1.1:443"), ipv4.ProtocolNumber)
	if err != nil {
		t.Fatal(err)
	}
	sent := bytes.Repeat([]byte("ciao"), 1<<20)
	go func() { c.Write(sent); c.CloseWrite() }()
	c.SetReadDeadline(time.Now().Add(20 * time.Second))
	if got, err := io.ReadAll(c); err != nil || !bytes.Equal(got, sent) {
		t.Fatalf("got %d bytes of %d, %v", len(got), len(sent), err)
	}
	if _, err := gonet.DialContextTCP(ctx, s, full("1.1.1.1:444"), ipv4.ProtocolNumber); err == nil || ctx.Err() != nil {
		t.Errorf("a refused connection gave %v", err)
	}

	open, err := gonet.DialContextTCP(ctx, s, full("1.1.1.1:443"), ipv4.ProtocolNumber)
	if err != nil {
		t.Fatal(err)
	}
	_ = open
	done := make(chan struct{})
	go func() { f.Close(); close(done) }()
	select {
	case <-done:
	case <-time.After(5 * time.Second):
		t.Error("Close hangs on an open connection")
	}
}

func TestUDP(t *testing.T) {
	server, err := net.ListenPacket("udp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	defer server.Close()
	go func() {
		b := make([]byte, 2000)
		for {
			n, from, err := server.ReadFrom(b)
			if err != nil {
				return
			}
			server.WriteTo(append([]byte("re: "), b[:n]...), from)
		}
	}()
	s, _ := phone(t, func(ctx context.Context, network, _ string) (net.Conn, error) {
		return new(net.Dialer).DialContext(ctx, network, server.LocalAddr().String())
	})
	to := full("9.9.9.9:443")
	c, err := gonet.DialUDP(s, nil, &to, ipv4.ProtocolNumber)
	if err != nil {
		t.Fatal(err)
	}
	c.SetDeadline(time.Now().Add(10 * time.Second))
	for range 3 {
		c.Write([]byte("ciao"))
		b := make([]byte, 100)
		if n, err := c.Read(b); err != nil || string(b[:n]) != "re: ciao" {
			t.Fatalf("got %q, %v", b[:n], err)
		}
	}
}
