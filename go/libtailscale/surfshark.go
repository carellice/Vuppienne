// Copyright (c) Vuppienne authors
// SPDX-License-Identifier: BSD-3-Clause

package libtailscale

// Surfshark runs next to Tailscale inside the same Android VPN, because Android
// allows only one VPN at a time. The VPN gets a default route; splitTUN hands
// packets for the tailnet to the Tailscale engine and everything else to a
// second wireguard-go device connected to the Surfshark server.

import (
	"context"
	"errors"
	"fmt"
	"log"
	"net"
	"net/netip"
	"os"
	"sync"
	"sync/atomic"
	"syscall"
	"time"

	"github.com/tailscale/wireguard-go/conn"
	"github.com/tailscale/wireguard-go/device"
	"github.com/tailscale/wireguard-go/tun"
	"tailscale.com/net/netns"
	"tailscale.com/types/ipproto"

	"vuppienne/approute"
	"vuppienne/direct"
	"vuppienne/snat"
	"vuppienne/surfconf"
)

type surfshark struct {
	conf *surfconf.Config
	dev  *device.Device
	tun  *surfTUN
}

type surfRequest struct {
	conf  string
	reply chan error
}

const udpGRO = 104 // UDP_GRO, missing from package syscall

var onSurfshark = make(chan surfRequest)

// SetSurfshark turns the Surfshark tunnel on with the given WireGuard config, or
// off when conf is empty. The VPN service must be running.
func SetSurfshark(conf string) error {
	req := surfRequest{conf: conf, reply: make(chan error, 1)}
	select {
	case onSurfshark <- req:
	case <-time.After(30 * time.Second):
		return errors.New("Tailscale non è ancora pronto, riprova")
	}
	return <-req.reply
}

// CheckSurfshark validates a WireGuard config without starting it.
func CheckSurfshark(conf string) error {
	_, err := surfconf.Parse(conf)
	return err
}

func (b *backend) setSurfshark(text string) error {
	if old := b.surf.Swap(nil); old != nil {
		old.dev.Close()
	}
	b.splitApps(false) // the choice of the apps may have changed: updateTUN reads it again
	if text == "" {
		return nil
	}
	if vpnService.service == nil {
		return errors.New("VPN non avviata")
	}
	c, err := surfconf.Parse(text)
	if err != nil {
		return err
	}
	endpoint, err := resolveEndpoint(c.Endpoint)
	if err != nil {
		return err
	}
	t := &surfTUN{in: make(chan []byte, 512), out: b.devices, events: make(chan tun.Event, 1), closed: make(chan struct{})}
	t.events <- tun.EventUp
	bind := conn.NewStdNetBind()
	dev := device.NewDevice(t, bind, device.NewLogger(device.LogLevelError, "surfshark: "))
	if err := dev.IpcSet(c.UAPI(endpoint)); err != nil {
		dev.Close()
		return fmt.Errorf("configurazione Surfshark: %w", err)
	}
	if err := dev.Up(); err != nil {
		dev.Close()
		return fmt.Errorf("avvio Surfshark: %w", err)
	}
	// the tunnel's own UDP sockets must not loop back into the VPN
	std := bind.(*conn.StdNetBind)
	for _, peek := range []func() (int, error){std.PeekLookAtSocketFd4, std.PeekLookAtSocketFd6} {
		fd, err := peek()
		if err != nil {
			continue
		}
		if !vpnService.service.Protect(int32(fd)) {
			log.Printf("surfshark: protect(%d) failed", fd)
		}
		// wireguard-go turns UDP_GRO on, but on Android it reads one packet at a time and
		// throws away the ones the kernel merged: on a fast network, nearly every download packet.
		if err := syscall.SetsockoptInt(fd, syscall.IPPROTO_UDP, udpGRO, 0); err != nil {
			log.Printf("surfshark: UDP_GRO off: %v", err) // a kernel without it never merges
		}
	}
	b.surf.Store(&surfshark{conf: c, dev: dev, tun: t})
	log.Printf("surfshark: up, endpoint %v", endpoint)
	return nil
}

// resolveEndpoint looks the server up, preferring IPv4 (Surfshark tunnels are IPv4).
func resolveEndpoint(hostport string) (netip.AddrPort, error) {
	host, port, err := net.SplitHostPort(hostport)
	if err != nil {
		return netip.AddrPort{}, fmt.Errorf("endpoint non valido: %q", hostport)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	ips, err := net.DefaultResolver.LookupNetIP(ctx, "ip", host)
	if err != nil || len(ips) == 0 {
		return netip.AddrPort{}, fmt.Errorf("server Surfshark %s non trovato: %v", host, err)
	}
	pick := ips[0]
	for _, ip := range ips {
		if ip.Unmap().Is4() {
			pick = ip.Unmap()
			break
		}
	}
	p, err := netip.ParseAddrPort(net.JoinHostPort(pick.String(), port))
	return p, err
}

// tailscaleRoutes holds the destinations that belong to Tailscale, set by updateTUN.
var tailscaleRoutes atomic.Pointer[[]netip.Prefix]

// With both VPNs on, the Android VPN carries only Tailscale's IPv4 address: Linux
// takes an interface's first address as the source for every route, so two
// addresses would send tailnet packets from Surfshark's address and Tailscale
// would drop them. Packets to and from Surfshark are translated instead; the
// Surfshark server only ever talks to our one address, so a fixed 1:1 mapping
// needs no connection tracking.
type nat struct{ tailscale, surfshark netip.Addr }

var surfNAT atomic.Pointer[nat]

// dstOf returns a packet's destination, invalid if it has none.
func dstOf(pkt []byte) netip.Addr {
	switch {
	case len(pkt) >= 20 && pkt[0]>>4 == 4:
		return netip.AddrFrom4([4]byte(pkt[16:20]))
	case len(pkt) >= 40 && pkt[0]>>4 == 6:
		return netip.AddrFrom16([16]byte(pkt[24:40]))
	}
	return netip.Addr{}
}

func toTailscale(dst netip.Addr) bool {
	if !dst.IsValid() {
		return true
	}
	if routes := tailscaleRoutes.Load(); routes != nil {
		for _, r := range *routes {
			if r.Contains(dst) {
				return true
			}
		}
	}
	return false
}

// appSplit sorts the packets of the apps that use only one of the two VPNs.
type appSplit struct {
	apps   *approute.Table
	direct *direct.Forwarder
}

// splitApps turns the sorting by app on or off; on again, it goes on as it was.
func (b *backend) splitApps(on bool) error {
	if on == (b.split.Load() != nil) {
		return nil
	}
	if !on {
		b.split.Swap(nil).direct.Close()
		return nil
	}
	service := vpnService.service
	owner := approute.ProcOwner
	if sdk, err := b.appCtx.GetSDKInt(); err == nil && sdk >= 29 {
		owner = func(proto ipproto.Proto, src, dst netip.AddrPort) int {
			return int(service.ConnectionOwner(int32(proto), src.Addr().String(), int32(src.Port()), dst.Addr().String(), int32(dst.Port())))
		}
	}
	// its sockets are protected, like Tailscale's own
	d, err := direct.New(defaultMTU, netns.NewDialer(log.Printf, b.netMon).DialContext, func(pkt []byte) {
		directIn.Add(1)
		b.devices.Write([][]byte{pkt}, 0)
	})
	if err != nil {
		return err
	}
	b.split.Store(&appSplit{
		apps:   approute.New(owner, func(uid int) int { return int(service.AppVPNs(int32(uid))) }),
		direct: d,
	})
	return nil
}

type path int

const (
	viaTailscale path = iota
	viaSurfshark
	viaDirect
)

// pathOf says where a packet goes while Surfshark is on. An app kept out of one VPN
// gets the path it would have if that VPN were off.
func pathOf(pkt []byte, apps *approute.Table) path {
	dst, vpns := dstOf(pkt), approute.Both
	if apps != nil {
		vpns = apps.VPNs(pkt)
	}
	tailnet := toTailscale(dst)
	switch {
	case tailnet && vpns&approute.Tailscale != 0:
		return viaTailscale
	case vpns&approute.Internet == 0, tailnet && isLAN(dst): // a home network that is also a subnet route
		return viaDirect
	}
	return viaSurfshark
}

// splitTUN is the device the Tailscale engine reads: it keeps only packets for
// Tailscale and diverts the rest while Surfshark is on.
type splitTUN struct {
	*multiTUN
	b *backend
}

// Packet counts for the diagnostics log.
var tailnetOut, tailnetIn, surfOut, surfIn, directOut, directIn atomic.Uint64

func init() {
	go func() {
		var last [6]uint64
		for range time.Tick(30 * time.Second) {
			now := [6]uint64{tailnetOut.Load(), tailnetIn.Load(), surfOut.Load(), surfIn.Load(), directOut.Load(), directIn.Load()}
			if now != last {
				log.Printf("vuppienne: packets tailnet out=%d in=%d, surfshark out=%d in=%d, direct out=%d in=%d", now[0], now[1], now[2], now[3], now[4], now[5])
				last = now
			}
		}
	}()
}

func (s *splitTUN) Write(bufs [][]byte, offset int) (int, error) {
	tailnetIn.Add(uint64(len(bufs)))
	return s.multiTUN.Write(bufs, offset)
}

func (s *splitTUN) Read(slab []byte, packets []tun.ReadPacket) (int, error) {
	for {
		n, err := s.multiTUN.Read(slab, packets)
		surf := s.b.surf.Load()
		if surf == nil {
			return n, err
		}
		var apps *approute.Table
		split := s.b.split.Load()
		if split != nil {
			apps = split.apps
		}
		kept := 0
		for _, p := range packets[:n] {
			pkt := slab[p.Offset : p.Offset+p.Size]
			switch pathOf(pkt, apps) {
			case viaTailscale:
				packets[kept] = p
				kept++
				tailnetOut.Add(1)
			case viaSurfshark:
				surf.tun.inject(pkt)
				surfOut.Add(1)
			case viaDirect:
				split.direct.Inject(pkt)
				directOut.Add(1)
			}
		}
		if kept > 0 || err != nil {
			return kept, err
		}
	}
}

// surfTUN is the Surfshark device's view of the VPN: it reads the diverted
// packets and writes decrypted ones straight back to the Android VPN.
type surfTUN struct {
	in     chan []byte
	out    tun.Device
	events chan tun.Event
	closed chan struct{}
	once   sync.Once
}

func (t *surfTUN) inject(pkt []byte) {
	pkt = append([]byte(nil), pkt...)
	if n := surfNAT.Load(); n != nil {
		snat.Rewrite(pkt, true, n.tailscale, n.surfshark)
	}
	select {
	case t.in <- pkt:
	default: // full: drop, like a busy link
	}
}

func (t *surfTUN) File() *os.File { return nil }

func (t *surfTUN) Read(slab []byte, packets []tun.ReadPacket) (int, error) {
	var pkt []byte
	select {
	case pkt = <-t.in:
	case <-t.closed:
		return 0, os.ErrClosed
	}
	n, off := 0, tun.ReadPacketSpacing
	for {
		if off+len(pkt)+tun.ReadPacketSpacing > len(slab) {
			if n == 0 {
				return 0, tun.ErrTooManySegments
			}
			// shortcut: a packet that does not fit this batch is dropped; batches are one packet on Android.
			return n, nil
		}
		copy(slab[off:], pkt)
		packets[n] = tun.ReadPacket{Offset: off, Size: len(pkt)}
		n++
		off += len(pkt) + tun.ReadPacketSpacing
		if n == len(packets) {
			return n, nil
		}
		select {
		case pkt = <-t.in:
		default:
			return n, nil
		}
	}
}

func (t *surfTUN) Write(bufs [][]byte, offset int) (int, error) {
	surfIn.Add(uint64(len(bufs)))
	if n := surfNAT.Load(); n != nil {
		for _, b := range bufs {
			snat.Rewrite(b[offset:], false, n.surfshark, n.tailscale)
		}
	}
	return t.out.Write(bufs, offset)
}
func (t *surfTUN) MTU() (int, error)                            { return defaultMTU, nil }
func (t *surfTUN) Name() (string, error)                        { return "surfshark", nil }
func (t *surfTUN) Events() <-chan tun.Event                     { return t.events }
func (t *surfTUN) BatchSize() int                               { return 1 }

func (t *surfTUN) Close() error {
	t.once.Do(func() {
		close(t.closed)
		close(t.events)
	})
	return nil
}
