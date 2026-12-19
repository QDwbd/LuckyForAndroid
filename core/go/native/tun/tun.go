package tun

import (
	"encoding/json"
	"errors"
	"io"
	"net"
	"net/netip"
	"strings"
	"syscall"

	C "github.com/metacubex/mihomo/constant"
	LC "github.com/metacubex/mihomo/listener/config"
	"github.com/metacubex/mihomo/listener/sing_tun"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
)

// Start 接管 fd 的所有权：成功时由返回的 Closer 关闭，失败时也在返回前关掉，
// 调用方不要再关。唯一例外是 fd 本身无效（<=0）时没有可关的东西。
func Start(fd int, stack, gateway, portal, dns string) (io.Closer, error) {
	log.Debugln("TUN: fd = %d, stack = %s, gateway = %s, portal = %s, dns = %s", fd, stack, gateway, portal, dns)

	if fd <= 0 {
		// sing-tun 把 0 当成自己开设备，负数是 establish 失败的残值，都不能放行
		return nil, errors.New("invalid tun fd")
	}

	tunStack, ok := C.StackTypeMapping[strings.ToLower(stack)]
	if !ok {
		tunStack = C.TunSystem
	}

	var prefix4 []netip.Prefix
	var prefix6 []netip.Prefix
	for _, gatewayStr := range strings.Split(gateway, ",") { // "172.19.0.1/30" or "172.19.0.1/30,fdfe:dcba:9876::1/126"
		gatewayStr = strings.TrimSpace(gatewayStr)
		if len(gatewayStr) == 0 {
			continue
		}
		prefix, err := netip.ParsePrefix(gatewayStr)
		if err != nil {
			log.Errorln("TUN: %s", err)

			// fd 还没交给 sing_tun，所有权在我们手里，失败要关掉，
			// 否则 VPN 接口开着没人读、全机黑洞流量。
			_ = syscall.Close(fd)

			return nil, err
		}

		if prefix.Addr().Is4() {
			prefix4 = append(prefix4, prefix)
		} else {
			prefix6 = append(prefix6, prefix)
		}
	}

	var dnsHijack []string
	for _, dnsStr := range strings.Split(dns, ",") { // "172.19.0.2" or "0.0.0.0"
		dnsStr = strings.TrimSpace(dnsStr)
		if len(dnsStr) == 0 {
			continue
		}
		dnsHijack = append(dnsHijack, net.JoinHostPort(dnsStr, "53"))
	}

	options := LC.Tun{
		Enable:              true,
		Device:              sing_tun.InterfaceName,
		Stack:               tunStack,
		DNSHijack:           dnsHijack,
		AutoRoute:           false, // had set route in TunService.kt
		AutoDetectInterface: false, // implements by VpnService::protect
		Inet4Address:        prefix4,
		Inet6Address:        prefix6,
		MTU:                 9000, // private const val TUN_MTU = 9000 in TunService.kt
		FileDescriptor:      fd,
	}

	tunOptions, _ := json.Marshal(options)
	log.Debugln("%s", string(tunOptions))

	// sing_tun.New 接管 fd：已核对 sing-tun 源码，fd>0 时它用 os.NewFile
	// 直接包住这个 fd（不 dup），tunIf.Close() 关的就是它；New 失败时
	// server.go 的 defer 保证 fd 被关（tunIf 已建走 tunIf.Close()，
	// 没建直接关 fd）。所以这里失败不能再关，否则 double-close 可能
	// 关掉被复用的新 fd。
	listener, err := sing_tun.New(options, tunnel.Tunnel)
	if err != nil {
		log.Errorln("TUN: %s", err)
		return nil, err
	}

	return listener, nil
}
