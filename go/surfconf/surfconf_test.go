package surfconf

import (
	"net/netip"
	"strings"
	"testing"
)

const sample = `[Interface]
PrivateKey = yAnz5TF+lXXJte14tji3zlMNq+hd2rYUIgJBgB3fBmk=
Address = 10.14.0.2/16, fd00::2
DNS = 162.252.172.57, 149.154.159.92

[Peer] # Surfshark
PublicKey = xTIBA5rboUvnH4htodjb6e697QjLERt1NAB4mZqp8Dg=
AllowedIPs = 0.0.0.0/0
Endpoint = it-mil.prod.surfshark.com:51820
`

func TestParse(t *testing.T) {
	c, err := Parse(sample)
	if err != nil {
		t.Fatal(err)
	}
	if c.Endpoint != "it-mil.prod.surfshark.com:51820" || len(c.Addresses) != 2 || len(c.DNS) != 2 {
		t.Fatalf("got %+v", c)
	}
	if c.Addresses[1] != netip.MustParsePrefix("fd00::2/128") {
		t.Fatalf("bare address: %v", c.Addresses[1])
	}
	u := c.UAPI(netip.MustParseAddrPort("1.2.3.4:51820"))
	for _, want := range []string{"private_key=c809f3e5", "public_key=c5320103", "endpoint=1.2.3.4:51820", "allowed_ip=0.0.0.0/0"} {
		if !strings.Contains(u, want) {
			t.Errorf("UAPI missing %q:\n%s", want, u)
		}
	}
	if _, err := Parse("[Interface]\nAddress = 10.0.0.1/32\n"); err == nil {
		t.Error("incomplete config accepted")
	}
}

// A Proton VPN config as its site downloads it: comments, an IPv6 address and the endpoint as an IP.
const proton = `[Interface]
# Key for vuppienne
# Bouncing = 7
# NetShield = 1
# VPN Accelerator = on
PrivateKey = yAnz5TF+lXXJte14tji3zlMNq+hd2rYUIgJBgB3fBmk=
Address = 10.2.0.2/32, 2a07:b944::2:2/128
DNS = 10.2.0.1, 2a07:b944::2:1

[Peer]
# IT#12
PublicKey = xTIBA5rboUvnH4htodjb6e697QjLERt1NAB4mZqp8Dg=
AllowedIPs = 0.0.0.0/0, ::/0
Endpoint = 185.159.157.1:51820
`

func TestParseProton(t *testing.T) {
	c, err := Parse(proton)
	if err != nil {
		t.Fatal(err)
	}
	if c.Endpoint != "185.159.157.1:51820" || len(c.Addresses) != 2 || c.DNS[0] != netip.MustParseAddr("10.2.0.1") {
		t.Fatalf("got %+v", c)
	}
}
