package approute

import (
	"encoding/binary"
	"encoding/hex"
	"net/netip"
	"os"
	"strconv"
	"strings"

	"tailscale.com/types/ipproto"
)

// ProcOwner finds the uid of a connection in /proc/net, or -1. It is for Android 9 and
// older: later versions close /proc/net to apps and have getConnectionOwnerUid instead.
func ProcOwner(proto ipproto.Proto, src, dst netip.AddrPort) int {
	name := "/proc/net/udp"
	if proto == ipproto.TCP {
		name = "/proc/net/tcp"
	}
	// Java sockets are IPv6 ones even when they talk IPv4
	six, _ := os.ReadFile(name + "6")
	four, _ := os.ReadFile(name)
	return find(string(six)+"\n"+string(four), src, dst)
}

func find(table string, src, dst netip.AddrPort) int {
	unconnected := -1
	for line := range strings.Lines(table) {
		f := strings.Fields(line)
		if len(f) < 8 {
			continue
		}
		local, ok := parseAddr(f[1])
		if !ok || local.Port() != src.Port() || local.Addr() != src.Addr() && !local.Addr().IsUnspecified() {
			continue
		}
		remote, ok := parseAddr(f[2])
		uid, err := strconv.Atoi(f[7])
		if !ok || err != nil {
			continue
		}
		if remote == dst {
			return uid
		}
		if remote.Addr().IsUnspecified() && remote.Port() == 0 {
			unconnected = uid // a UDP socket that sends to anyone, or a listening one
		}
	}
	return unconnected
}

// parseAddr reads "0100007F:1F90": the address in 32-bit words, each in the CPU's (little-endian) order.
func parseAddr(s string) (netip.AddrPort, bool) {
	a, p, _ := strings.Cut(s, ":")
	b, err := hex.DecodeString(a)
	port, perr := strconv.ParseUint(p, 16, 16)
	if err != nil || perr != nil || len(b)%4 != 0 {
		return netip.AddrPort{}, false
	}
	for i := 0; i < len(b); i += 4 {
		binary.BigEndian.PutUint32(b[i:], binary.LittleEndian.Uint32(b[i:]))
	}
	ip, ok := netip.AddrFromSlice(b)
	return netip.AddrPortFrom(ip.Unmap(), uint16(port)), ok
}
