package snat

import (
	"encoding/binary"
	"net/netip"
	"testing"
)

func sum(b []byte, start uint32) uint16 {
	s := start
	for i := 0; i+1 < len(b); i += 2 {
		s += uint32(binary.BigEndian.Uint16(b[i:]))
	}
	if len(b)%2 == 1 {
		s += uint32(b[len(b)-1]) << 8
	}
	for s>>16 != 0 {
		s = s&0xffff + s>>16
	}
	return ^uint16(s)
}

// udp builds an IPv4/UDP packet with valid checksums.
func udp(src, dst netip.Addr) []byte {
	payload := []byte("ciao tailnet")
	p := make([]byte, 20+8+len(payload))
	p[0], p[8], p[9] = 0x45, 64, 17
	binary.BigEndian.PutUint16(p[2:], uint16(len(p)))
	s, d := src.As4(), dst.As4()
	copy(p[12:], s[:])
	copy(p[16:], d[:])
	binary.BigEndian.PutUint16(p[20:], 40000)
	binary.BigEndian.PutUint16(p[22:], 53)
	binary.BigEndian.PutUint16(p[24:], uint16(8+len(payload)))
	copy(p[28:], payload)
	binary.BigEndian.PutUint16(p[10:], sum(p[:20], 0))
	binary.BigEndian.PutUint16(p[26:], udpSum(p))
	return p
}

func udpSum(p []byte) uint16 {
	var pseudo uint32
	for i := 12; i < 20; i += 2 {
		pseudo += uint32(binary.BigEndian.Uint16(p[i:]))
	}
	pseudo += 17 + uint32(len(p)-20)
	c := append([]byte(nil), p[20:]...)
	c[6], c[7] = 0, 0
	return sum(c, pseudo)
}

func TestRewrite(t *testing.T) {
	ts, ss, far := netip.MustParseAddr("100.101.102.103"), netip.MustParseAddr("10.14.0.2"), netip.MustParseAddr("1.1.1.1")
	p := udp(ts, far)
	Rewrite(p, true, ts, ss)
	if got := netip.AddrFrom4([4]byte(p[12:16])); got != ss {
		t.Fatalf("src = %v, want %v", got, ss)
	}
	if sum(p[:20], 0) != 0 {
		t.Error("IP checksum wrong after SNAT")
	}
	if want := udpSum(p); binary.BigEndian.Uint16(p[26:]) != want {
		t.Error("UDP checksum wrong after SNAT")
	}

	reply := udp(far, ss)
	Rewrite(reply, false, ss, ts)
	if got := netip.AddrFrom4([4]byte(reply[16:20])); got != ts {
		t.Fatalf("dst = %v, want %v", got, ts)
	}
	if sum(reply[:20], 0) != 0 || binary.BigEndian.Uint16(reply[26:]) != udpSum(reply) {
		t.Error("checksums wrong after DNAT")
	}

	other := udp(far, netip.MustParseAddr("8.8.8.8"))
	before := string(other)
	Rewrite(other, false, ss, ts)
	if string(other) != before {
		t.Error("packet for another address was changed")
	}
}
