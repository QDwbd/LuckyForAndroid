//go:build android && lqwbd

package dns

import (
	"sync"

	"github.com/metacubex/mihomo/component/resolver"
)

var systemResolver []dnsClient
var systemResolverMu sync.RWMutex

func FlushCacheWithDefaultResolver() {
	if r := resolver.DefaultResolver; r != nil {
		r.ClearCache()
	}
	if r := resolver.SystemResolver; r != nil {
		r.ClearCache()
	}
	resolver.ResetConnection()
}

func UpdateSystemDNS(addr []string) {
	ns := make([]NameServer, 0, len(addr))
	for _, d := range addr {
		ns = append(ns, NameServer{Addr: d})
	}

	clients := transform(ns, nil)

	systemResolverMu.Lock()
	defer systemResolverMu.Unlock()

	systemResolver = clients
}

func (c *systemClient) getDnsClients() ([]dnsClient, error) {
	systemResolverMu.RLock()
	defer systemResolverMu.RUnlock()

	return systemResolver, nil
}

func (c *systemClient) ResetConnection() {
	systemResolverMu.RLock()
	clients := systemResolver
	systemResolverMu.RUnlock()

	for _, r := range clients {
		r.ResetConnection()
	}
}
