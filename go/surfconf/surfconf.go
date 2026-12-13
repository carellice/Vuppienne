// Package surfconf reads a wg-quick style WireGuard config, the format Surfshark's
// manual setup page downloads, and turns it into wireguard-go UAPI settings.
package surfconf

import (
	"encoding/base64"
	"encoding/hex"
	"errors"
	"fmt"
	"net/netip"
	"strings"
)

type Config struct {
	PrivateKey   string // hex
	PublicKey    string // hex
	PresharedKey string // hex, may be empty
	Endpoint     string // host:port, the host may be a name
	Addresses    []netip.Prefix
	DNS          []netip.Addr
}

func Parse(text string) (*Config, error) {
	c := &Config{}
	section := ""
	for _, line := range strings.Split(text, "\n") {
		line = strings.TrimSpace(line)
		if i := strings.IndexAny(line, "#;"); i >= 0 {
			line = strings.TrimSpace(line[:i])
		}
		if line == "" {
			continue
		}
		if strings.HasPrefix(line, "[") {
			section = strings.ToLower(strings.Trim(line, "[] "))
			continue
		}
		key, value, ok := strings.Cut(line, "=")
		if !ok {
			return nil, fmt.Errorf("riga non valida: %q", line)
		}
		key, value = strings.ToLower(strings.TrimSpace(key)), strings.TrimSpace(value)
		var err error
		switch section + "." + key {
		case "interface.privatekey":
			c.PrivateKey, err = hexKey(value)
		case "peer.publickey":
			c.PublicKey, err = hexKey(value)
		case "peer.presharedkey":
			c.PresharedKey, err = hexKey(value)
		case "peer.endpoint":
			c.Endpoint = value
		case "interface.address":
			for _, s := range list(value) {
				p, perr := netip.ParsePrefix(s)
				if perr != nil {
					a, aerr := netip.ParseAddr(s)
					if aerr != nil {
						return nil, fmt.Errorf("indirizzo non valido: %q", s)
					}
					p = netip.PrefixFrom(a, a.BitLen())
				}
				c.Addresses = append(c.Addresses, p)
			}
		case "interface.dns":
			for _, s := range list(value) {
				if a, aerr := netip.ParseAddr(s); aerr == nil {
					c.DNS = append(c.DNS, a)
				}
			}
		}
		if err != nil {
			return nil, err
		}
	}
	if c.PrivateKey == "" || c.PublicKey == "" || c.Endpoint == "" || len(c.Addresses) == 0 {
		return nil, errors.New("configurazione WireGuard incompleta: servono PrivateKey, Address, PublicKey ed Endpoint")
	}
	return c, nil
}

// UAPI returns the wireguard-go settings: one peer that takes all traffic.
func (c *Config) UAPI(endpoint netip.AddrPort) string {
	var b strings.Builder
	fmt.Fprintf(&b, "private_key=%s\nreplace_peers=true\npublic_key=%s\n", c.PrivateKey, c.PublicKey)
	if c.PresharedKey != "" {
		fmt.Fprintf(&b, "preshared_key=%s\n", c.PresharedKey)
	}
	fmt.Fprintf(&b, "endpoint=%s\npersistent_keepalive_interval=25\nreplace_allowed_ips=true\nallowed_ip=0.0.0.0/0\nallowed_ip=::/0\n", endpoint)
	return b.String()
}

func hexKey(b64 string) (string, error) {
	raw, err := base64.StdEncoding.DecodeString(b64)
	if err != nil || len(raw) != 32 {
		return "", fmt.Errorf("chiave non valida: %q", b64)
	}
	return hex.EncodeToString(raw), nil
}

func list(s string) []string {
	var out []string
	for _, part := range strings.Split(s, ",") {
		if part = strings.TrimSpace(part); part != "" {
			out = append(out, part)
		}
	}
	return out
}
