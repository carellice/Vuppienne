package ranges_calc

import (
	"net/netip"
	"testing"
)

// The home ranges minus a resolver inside the VPN tunnel (Proton VPN's 10.2.0.1).
func TestLanMinusTunnelDNS(t *testing.T) {
	lans := []netip.Prefix{netip.MustParsePrefix("10.0.0.0/8"), netip.MustParsePrefix("192.168.0.0/16"), netip.MustParsePrefix("fe80::/10")}
	v4, v6, err := Calculate(lans, []netip.Prefix{netip.MustParsePrefix("10.2.0.1/32")})
	if err != nil {
		t.Fatal(err)
	}
	for _, p := range v4 {
		if p.Contains(netip.MustParseAddr("10.2.0.1")) {
			t.Fatalf("10.2.0.1 still excluded by %v", p)
		}
	}
	for _, a := range []string{"10.2.0.2", "10.0.0.1", "10.255.255.255", "192.168.1.1"} {
		found := false
		for _, p := range v4 {
			found = found || p.Contains(netip.MustParseAddr(a))
		}
		if !found {
			t.Fatalf("%s no longer a home address: %v", a, v4)
		}
	}
	if len(v6) != 1 || v6[0] != netip.MustParsePrefix("fe80::/10") {
		t.Fatalf("v6 = %v", v6)
	}
	// no resolver to carve out: same ranges back
	v4, _, _ = Calculate(lans, nil)
	if len(v4) != 2 {
		t.Fatalf("v4 = %v", v4)
	}
}
