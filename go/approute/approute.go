// Package approute tells which of the two VPNs the app behind a packet uses, when
// "App e VPN" keeps some apps out of only one of them. Android can only keep an app
// out of both.
package approute

import (
	"net/netip"
	"time"

	"tailscale.com/net/packet"
	"tailscale.com/types/ipproto"
)

// What an app uses, as bits.
const (
	Tailscale = 1
	Internet  = 2
	Both      = Tailscale | Internet
)

const (
	maxFlows = 4096
	// a UDP port passes from one app to another without a trace in the packets
	udpFresh = 30 * time.Second
)

type flow struct {
	proto    ipproto.Proto
	src, dst netip.AddrPort
}

type answer struct {
	vpns int
	at   time.Time
}

// Table remembers the answer for each connection. It is for one goroutine.
type Table struct {
	owner func(proto ipproto.Proto, src, dst netip.AddrPort) int
	vpns  func(uid int) int
	flows map[flow]answer
	p     packet.Parsed
}

// New makes a Table. owner finds the uid of a connection, negative if unknown;
// vpns says what the app with that uid uses.
func New(owner func(proto ipproto.Proto, src, dst netip.AddrPort) int, vpns func(uid int) int) *Table {
	return &Table{owner: owner, vpns: vpns, flows: map[flow]answer{}}
}

// VPNs returns what the app that sent pkt uses. In doubt, and for the system, both.
// shortcut: pings and the later pieces of a fragmented packet name no connection, so they
// count as both; track fragments if an app that sends large UDP packets needs it.
func (t *Table) VPNs(pkt []byte) int {
	t.p.Decode(pkt)
	tcp := t.p.IPProto == ipproto.TCP
	// Android asks the DNS for every app itself: names always go through the VPNs
	if !tcp && t.p.IPProto != ipproto.UDP || t.p.Dst.Port() == 53 {
		return Both
	}
	f := flow{t.p.IPProto, t.p.Src, t.p.Dst}
	a, ok := t.flows[f]
	// a closed TCP connection has no owner any more but still sends its last packets: only a new one asks again
	if ok && (tcp && !t.p.IsTCPSyn() || !tcp && time.Since(a.at) < udpFresh) {
		return a.vpns
	}
	a = answer{Both, time.Now()}
	if uid := t.owner(f.proto, f.src, f.dst); isApp(uid) {
		a.vpns = t.vpns(uid)
	}
	if len(t.flows) >= maxFlows {
		clear(t.flows) // the live ones are asked again
	}
	t.flows[f] = a
	return a.vpns
}

// isApp tells installed apps from the system's own users; each Android user has 100000 uids.
func isApp(uid int) bool { return uid >= 0 && uid%100000 >= 10000 }
