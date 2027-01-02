// Copyright (c) Tailscale Inc & AUTHORS
// SPDX-License-Identifier: BSD-3-Clause

package libtailscale

import (
	"errors"
	"fmt"
	"log"
	"net/netip"
	"runtime/debug"
	"strings"
	"syscall"

	"vuppienne/libtailscale/ifaceparse"
	rangescalc "vuppienne/libtailscale/ranges_calc"
	"github.com/tailscale/wireguard-go/tun"
	"tailscale.com/net/dns"
	"tailscale.com/net/netmon"
	"tailscale.com/util/dnsname"
	"tailscale.com/wgengine/router"
)

// errVPNNotPrepared is used when VPNService.Builder.establish returns
// null, either because the VPNService is not yet prepared or because
// VPN status was revoked.
var errVPNNotPrepared = errors.New("VPN service not prepared or was revoked")

// errMultipleUsers is used when we get a "INTERACT_ACROSS_USERS" error, which
// happens due to a bug in Android. See:
//
//	https://github.com/tailscale/tailscale/issues/2180
var errMultipleUsers = errors.New("VPN cannot be created on this device due to an Android bug with multiple users")

// VpnService contains the IPNService class from Android, the file descriptor, and whether the descriptor has been detached.
type VpnService struct {
	service    IPNService
	fd         int32
	fdDetached bool
}

var vpnService = &VpnService{}

// Report interfaces in the device in net.Interface format.
func (a *App) getInterfaces() ([]netmon.Interface, error) {
	jsonStr, err := a.appCtx.GetInterfacesAsJson()
	if err != nil {
		return nil, err
	}
	jsonStr = strings.TrimSpace(jsonStr)
	if jsonStr == "" {
		return nil, nil
	}

	ifaces, st, err := ifaceparse.ParseInterfacesJSONAsNetmon([]byte(jsonStr))
	if err != nil {
		return nil, err
	}

	if st.IfacesSkipped > 0 || st.AddrsSkipped > 0 {
		log.Printf("getInterfaces(JSON): parsed %d/%d ifaces, %d/%d addrs (skipped %d ifaces, %d addrs)",
			st.IfacesParsed, st.IfacesTotal, st.AddrsParsed, st.AddrsTotal, st.IfacesSkipped, st.AddrsSkipped)

	}

	return ifaces, nil
}

// googleDNSServers are used on ChromeOS, where an empty VpnBuilder DNS setting results
// in erasing the platform DNS servers. The developer docs say this is not supposed to happen,
// but nonetheless it does.
var googleDNSServers = []netip.Addr{
	netip.MustParseAddr("8.8.8.8"),
	netip.MustParseAddr("8.8.4.4"),
	netip.MustParseAddr("2001:4860:4860::8888"),
	netip.MustParseAddr("2001:4860:4860::8844"),
}

func (b *backend) updateTUN(rcfg *router.Config, dcfg *dns.OSConfig) error {
	// Remember what Tailscale asked for, not the Surfshark-extended copy built
	// below: the backend compares the next config with this one, and a mismatch
	// rebuilds the VPN, which Tailscale sees as a network change and answers with
	// yet another config, round and round.
	askedR, askedD := rcfg, dcfg
	b.logger.Logf("updateTUN: changed")
	defer b.logger.Logf("updateTUN: finished")

	surf := b.surf.Load()
	tailscaleRoutes.Store(&rcfg.Routes)
	if len(rcfg.LocalAddrs) == 0 && surf == nil {
		b.logger.Logf("updateTUN: closing old TUNs")
		b.CloseTUNs()
		b.logger.Logf("updateTUN: closed old TUNs")
		return nil
	}

	tailscaleOn := len(rcfg.LocalAddrs) > 0
	builder := vpnService.service.NewBuilder(tailscaleOn, surf != nil)
	if err := b.splitApps(tailscaleOn && surf != nil && vpnService.service.SplitsApps()); err != nil {
		return err
	}
	b.logger.Logf("updateTUN: got new builder")

	if err := builder.SetMTU(defaultMTU); err != nil {
		return err
	}
	b.logger.Logf("updateTUN: set MTU")
	if surf != nil && (dcfg == nil || len(dcfg.Nameservers) == 0) {
		// no MagicDNS: ask Surfshark's resolvers, through the tunnel
		dcfg = &dns.OSConfig{Nameservers: surf.conf.DNS}
	}
	if surf != nil {
		// Surfshark takes everything Tailscale does not: add the default routes.
		// Tailscale's own sockets and Surfshark's are protected, so they bypass the VPN.
		withDefault := *rcfg
		withDefault.Routes = append(append([]netip.Prefix(nil), rcfg.Routes...),
			netip.MustParsePrefix("0.0.0.0/0"), netip.MustParsePrefix("::/0"))
		// keep the home network reachable (TV casting, local servers), unless a
		// Tailscale subnet route lives there
		var lans []netip.Prefix
		for _, lan := range lanRanges {
			if !overlapsAny(lan, rcfg.Routes) {
				lans = append(lans, lan)
			}
		}
		// but a resolver inside the tunnel stays in it (Proton VPN's is 10.2.0.1)
		var tunnelDNS []netip.Prefix
		for _, a := range surf.conf.DNS {
			tunnelDNS = append(tunnelDNS, netip.PrefixFrom(a, a.BitLen()))
		}
		lan4, lan6, err := rangescalc.Calculate(lans, tunnelDNS)
		if err != nil {
			return err
		}
		withDefault.LocalRoutes = append(append(append([]netip.Prefix(nil), rcfg.LocalRoutes...), lan4...), lan6...)
		rcfg = &withDefault
	}
	if dcfg != nil {
		nameservers := dcfg.Nameservers
		if b.avoidEmptyDNS && len(nameservers) == 0 {
			nameservers = googleDNSServers
		}
		for _, dns := range nameservers {
			if surf != nil && dns.Is6() {
				continue // no IPv6 on the VPN while Surfshark is on
			}
			if err := builder.AddDNSServer(dns.String()); err != nil {
				return err
			}
		}
		for _, dom := range dcfg.SearchDomains {
			if err := builder.AddSearchDomain(dom.WithoutTrailingDot()); err != nil {
				return err
			}
		}
		b.logger.Logf("updateTUN: set nameservers")
	}

	// Decide whether to use ExcludeRoute (API 33+) or compute included prefixes
	// and pass them to AddRoute (older APIs).
	useExclude := false
	if sdk, err := b.appCtx.GetSDKInt(); err == nil && sdk >= 33 {
		useExclude = true
	}

	if useExclude {
		// For API 33+, use ExcludeRoute for LocalRoutes and AddRoute for Routes.
		for _, route := range rcfg.Routes {
			// Normalize route address; Builder.addRoute does not accept non-zero masked bits.
			route = route.Masked()
			if err := builder.AddRoute(route.Addr().String(), int32(route.Bits())); err != nil {
				return err
			}
		}

		for _, route := range rcfg.LocalRoutes {
			addr := route.Addr()
			if addr.IsLoopback() {
				continue // Skip the loopback addresses since VpnService throws an exception for those (both IPv4 and IPv6) - see https://android.googlesource.com/platform/frameworks/base/+/c741553/core/java/android/net/VpnService.java#303
			}
			route = route.Masked()
			if err := builder.ExcludeRoute(route.Addr().String(), int32(route.Bits())); err != nil {
				return err
			}
		}

		b.logger.Logf("updateTUN: added %d routes (exclude-mode), localRoutes=%d", len(rcfg.Routes), len(rcfg.LocalRoutes))
	} else {
		// Older APIs: compute allowed-minus-disallowed prefixes and AddRoute them.
		prefixesV4, prefixesV6, err := rangescalc.Calculate(rcfg.Routes, rcfg.LocalRoutes)
		if err != nil {
			b.logger.Logf("updateTUN: route calculation error: %v", err)
			return err
		}

		for _, route := range prefixesV4 {
			route = route.Masked()
			if err := builder.AddRoute(route.Addr().String(), int32(route.Bits())); err != nil {
				return err
			}
		}
		for _, route := range prefixesV6 {
			route = route.Masked()
			if err := builder.AddRoute(route.Addr().String(), int32(route.Bits())); err != nil {
				return err
			}
		}

		b.logger.Logf(
			"updateTUN: added routes: v4=%d v6=%d total=%d (input routes=%d, localRoutes=%d)",
			len(prefixesV4),
			len(prefixesV6),
			len(prefixesV4)+len(prefixesV6),
			len(rcfg.Routes),
			len(rcfg.LocalRoutes),
		)
		b.logger.Logf("updateTUN: input routes: %v", rcfg.Routes)
		b.logger.Logf("updateTUN: input local routes: %v", rcfg.LocalRoutes)
		b.logger.Logf("updateTUN: effective routes v4: %v", prefixesV4)
		b.logger.Logf("updateTUN: effective routes v6: %v", prefixesV6)
	}

	// Surfshark's own address is used only when Tailscale has none; otherwise
	// Surfshark traffic is translated to and from Tailscale's address (see surfNAT).
	var tsV4 netip.Addr
	for _, addr := range rcfg.LocalAddrs {
		if addr.Addr().Is4() {
			tsV4 = addr.Addr()
			break
		}
	}
	addrs := rcfg.LocalAddrs
	surfNAT.Store(nil)
	if surf != nil {
		var ssV4 netip.Addr
		for _, a := range surf.conf.Addresses {
			if a.Addr().Is4() {
				ssV4 = a.Addr()
				break
			}
		}
		if tsV4.IsValid() && ssV4.IsValid() {
			surfNAT.Store(&nat{tailscale: tsV4, surfshark: ssV4})
			// IPv4 only: Surfshark carries no IPv6, so a Tailscale IPv6 address
			// would make apps try IPv6 to the internet and hang until they gave up.
			// With no IPv6 address the ::/0 route blocks IPv6 at once and apps
			// fall back to IPv4; the tailnet answers on IPv4 too.
			addrs = []netip.Prefix{netip.PrefixFrom(tsV4, tsV4.BitLen())}
		} else if !tsV4.IsValid() {
			addrs = append(append([]netip.Prefix(nil), surf.conf.Addresses...), rcfg.LocalAddrs...)
		}
	}
	for _, addr := range addrs {
		if err := builder.AddAddress(addr.Addr().String(), int32(addr.Bits())); err != nil {
			return err
		}
	}
	b.logger.Logf("updateTUN: added local addrs %v, surfshark=%v nat=%v", addrs, surf != nil, surfNAT.Load())

	parcelFD, err := builder.Establish()
	if err != nil {
		if strings.Contains(err.Error(), "INTERACT_ACROSS_USERS") {
			// Update VPN status if VPN interface cannot be created
			b.logger.Logf("updateTUN: could not establish VPN because %v", err)
			vpnService.service.UpdateVpnStatus(false)
			return errMultipleUsers
		}
		return fmt.Errorf("VpnService.Builder.establish: %v", err)
	}
	log.Printf("Setting vpn activity status to true")
	vpnService.service.UpdateVpnStatus(true)
	b.logger.Logf("updateTUN: established VPN")

	if parcelFD == nil {
		b.logger.Logf("updateTUN: could not establish VPN because builder.Establish returned a nil ParcelFileDescriptor")
		return errVPNNotPrepared
	}

	// detachFd.
	tunFD, err := parcelFD.Detach()
	vpnService.fdDetached = true
	vpnService.fd = tunFD

	if err != nil {
		return fmt.Errorf("detachFd: %v", err)
	}
	b.logger.Logf("updateTUN: detached FD")

	// Create TUN device.
	tunDev, _, err := tun.CreateUnmonitoredTUNFromFD(int(tunFD))
	if err != nil {
		closeFileDescriptor()
		return err
	}
	b.logger.Logf("updateTUN: created TUN device")

	b.devices.add(tunDev)
	b.logger.Logf("updateTUN: added TUN device")

	b.lastCfg = askedR
	b.lastDNSCfg = askedD
	return nil
}

func closeFileDescriptor() error {
	if vpnService.fd != -1 && vpnService.fdDetached {
		err := syscall.Close(int(vpnService.fd))
		vpnService.fd = -1
		vpnService.fdDetached = false
		return fmt.Errorf("error closing file descriptor: %w", err)
	}
	return nil
}

// CloseVPN closes any active TUN devices.
func (b *backend) CloseTUNs() {
	b.lastCfg = nil
	b.devices.Shutdown()
}

// ifname is the interface name retrieved from LinkProperties on network change. If a network is lost, an empty string is passed in.
func (b *backend) NetworkChanged(ifname string) {
	defer func() {
		if p := recover(); p != nil {
			log.Printf("panic in NetworkChanged %s: %s", p, debug.Stack())
			panic(p)
		}
	}()

	// Set the interface name and alert the monitor.
	netmon.UpdateLastKnownDefaultRouteInterface(ifname)
	if b.netMon != nil {
		b.netMon.InjectEvent()
	} else {
		log.Printf("NetworkChanged: netMon is nil")
	}
}

var (
	// MagicDNS forwards other names from protected sockets, outside Surfshark;
	// with Surfshark on it uses Cloudflare, which Tailscale queries over DoH.
	cloudflareDNS = []netip.Addr{netip.MustParseAddr("1.1.1.1"), netip.MustParseAddr("1.0.0.1")}
)

var lanRanges = []netip.Prefix{
	netip.MustParsePrefix("10.0.0.0/8"),
	netip.MustParsePrefix("172.16.0.0/12"),
	netip.MustParsePrefix("192.168.0.0/16"),
	netip.MustParsePrefix("169.254.0.0/16"),
	netip.MustParsePrefix("fe80::/10"),
}

func isLAN(a netip.Addr) bool {
	for _, p := range lanRanges {
		if p.Contains(a) {
			return true
		}
	}
	return false
}

func overlapsAny(p netip.Prefix, list []netip.Prefix) bool {
	for _, q := range list {
		if p.Overlaps(q) && q.Bits() > 0 {
			return true
		}
	}
	return false
}

func (b *backend) getDNSBaseConfig() (ret dns.OSConfig, _ error) {
	if b.surf.Load() != nil {
		return dns.OSConfig{Nameservers: cloudflareDNS}, nil
	}
	defer func() {
		// If we couldn't find any base nameservers, ultimately fall back to
		// Google's. Normally Tailscale doesn't ever pick a default nameserver
		// for users but in this case Android's APIs for reading the underlying
		// DNS config are lacking, and almost all Android phones use Google
		// services anyway, so it's a reasonable default: it's an ecosystem the
		// user has selected by having an Android device.
		if len(ret.Nameservers) == 0 && b.appCtx.ShouldUseGoogleDNSFallback() {
			log.Printf("getDNSBaseConfig: none found; falling back to Google public DNS")
			ret.Nameservers = append(ret.Nameservers, googleDNSServers...)
		}
	}()
	baseConfig := b.getPlatformDNSConfig()
	lines := strings.Split(baseConfig, "\n")
	if len(lines) == 0 {
		return dns.OSConfig{}, nil
	}

	config := dns.OSConfig{}
	addrs := strings.Trim(lines[0], " \n")
	for _, addr := range strings.Split(addrs, " ") {
		ip, err := netip.ParseAddr(addr)
		if err == nil {
			config.Nameservers = append(config.Nameservers, ip)
		}
	}

	if len(lines) > 1 {
		for _, s := range strings.Split(strings.Trim(lines[1], " \n"), " ") {
			domain, err := dnsname.ToFQDN(s)
			if err != nil {
				log.Printf("getDNSBaseConfig: unable to parse %q: %v", s, err)
				continue
			}
			config.SearchDomains = append(config.SearchDomains, domain)
		}
	}

	return config, nil
}

func (b *backend) getPlatformDNSConfig() string {
	b.androidNetworkMu.RLock()
	defer b.androidNetworkMu.RUnlock()
	return b.androidNetwork.dnsConfig
}

func (b *backend) setCfg(rcfg *router.Config, dcfg *dns.OSConfig) error {
	return b.settings(rcfg, dcfg)
}
