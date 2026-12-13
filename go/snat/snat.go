// Package snat swaps one IPv4 address for another in a packet, fixing checksums.
package snat

import (
	"net/netip"

	"tailscale.com/net/packet"
	"tailscale.com/net/packet/checksum"
)

// Rewrite replaces from with to as the source (out) or destination (!out) of an
// IPv4 packet, in place. Other packets are left alone.
func Rewrite(pkt []byte, out bool, from, to netip.Addr) {
	if len(pkt) < 20 || pkt[0]>>4 != 4 {
		return
	}
	var p packet.Parsed
	p.Decode(pkt)
	if out && p.Src.Addr() == from {
		checksum.UpdateSrcAddr(&p, to)
	} else if !out && p.Dst.Addr() == from {
		checksum.UpdateDstAddr(&p, to)
	}
}
