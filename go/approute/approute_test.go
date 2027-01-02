package approute

import (
	"encoding/binary"
	"net/netip"
	"testing"

	"tailscale.com/types/ipproto"
)

const syn, ack = 0x02, 0x10

func pkt(proto byte, src, dst string, flags byte) []byte {
	s, d := netip.MustParseAddrPort(src), netip.MustParseAddrPort(dst)
	p := make([]byte, 40)
	p[0], p[8], p[9] = 0x45, 64, proto
	binary.BigEndian.PutUint16(p[2:], uint16(len(p)))
	copy(p[12:], s.Addr().AsSlice())
	copy(p[16:], d.Addr().AsSlice())
	binary.BigEndian.PutUint16(p[20:], s.Port())
	binary.BigEndian.PutUint16(p[22:], d.Port())
	if proto == 6 {
		p[32], p[33] = 5<<4, flags
	} else {
		binary.BigEndian.PutUint16(p[24:], 20)
	}
	return p
}

func TestVPNs(t *testing.T) {
	uid, asked := 10123, 0
	table := New(
		func(ipproto.Proto, netip.AddrPort, netip.AddrPort) int { asked++; return uid },
		func(u int) int {
			if u == 10123 || u == 1010123 {
				return Tailscale
			}
			return Both
		},
	)
	check := func(what string, p []byte, want, wantAsked int) {
		t.Helper()
		if got := table.VPNs(p); got != want || asked != wantAsked {
			t.Errorf("%s: vpns=%d asked=%d, want %d and %d", what, got, asked, want, wantAsked)
		}
	}
	const me, far = "100.64.0.1:40000", "1.1.1.1:443"
	check("chosen app", pkt(6, me, far, syn), Tailscale, 1)
	uid = -1 // the app closed it
	check("rest of the connection", pkt(6, me, far, ack), Tailscale, 1)
	uid = 10200
	check("same ports, another app", pkt(6, me, far, syn), Both, 2)
	uid = 10123
	check("udp", pkt(17, me, far, 0), Tailscale, 3)
	check("udp again", pkt(17, me, far, 0), Tailscale, 3)
	check("dns", pkt(17, me, "1.1.1.1:53", 0), Both, 3)
	check("ping", pkt(1, me, far, 0), Both, 3)
	uid = 1010123
	check("second Android user", pkt(17, me, "1.1.1.1:1", 0), Tailscale, 4)
	for i, system := range []int{-1, 0, 1000, 1001000} {
		uid = system
		check("system or unknown", pkt(17, me, netip.AddrPortFrom(netip.MustParseAddr("9.9.9.9"), uint16(1000+i)).String(), 0), Both, 5+i)
	}
	for i := range maxFlows * 2 {
		table.VPNs(pkt(17, me, netip.AddrPortFrom(netip.MustParseAddr("8.8.8.8"), uint16(100+i)).String(), 0))
	}
	if len(table.flows) > maxFlows {
		t.Errorf("%d flows kept", len(table.flows))
	}
}

func TestFind(t *testing.T) {
	// 100.64.0.1 -> 1.1.1.1:443 from an IPv6 socket, an unconnected UDP-style socket, a plain IPv4 one
	const table = `  sl  local_address                         remote_address                        st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
   0: 0000000000000000FFFF000001004064:9C40 0000000000000000FFFF000001010101:01BB 02 00000000:00000000 01:00000064 00000000 10123        0 4711 1
   1: 00000000000000000000000000000000:9C41 00000000000000000000000000000000:0000 07 00000000:00000000 00:00000000 00000000 10124        0 4712 1
  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode
   0: 01004064:9C42 01010101:01BB 01 00000000:00000000 00:00000000 00000000 10125        0 4713 1
`
	for _, c := range []struct {
		src, dst string
		want     int
	}{
		{"100.64.0.1:40000", "1.1.1.1:443", 10123},
		{"100.64.0.1:40000", "1.0.0.1:443", -1},
		{"100.64.0.1:40001", "1.0.0.1:443", 10124},
		{"100.64.0.1:40002", "1.1.1.1:443", 10125},
		{"100.64.0.9:40002", "1.1.1.1:443", -1},
	} {
		if got := find(table, netip.MustParseAddrPort(c.src), netip.MustParseAddrPort(c.dst)); got != c.want {
			t.Errorf("%s -> %s: uid %d, want %d", c.src, c.dst, got, c.want)
		}
	}
}
