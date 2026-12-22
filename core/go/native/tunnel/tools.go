package tunnel

import (
	"github.com/metacubex/mihomo/component/resolver"
	"github.com/metacubex/mihomo/component/updater"
	"github.com/metacubex/mihomo/dns"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel/statistic"
)

func FlushDnsCache() {
	if err := resolver.FlushFakeIP(); err != nil {
		log.Warnln("Flush fake-ip: %s", err.Error())
	}

	dns.FlushCacheWithDefaultResolver()
}

func UpdateGeoDatabases() error {
	return updater.UpdateGeoDatabases()
}

func QueryMemory() uint64 {
	return statistic.DefaultManager.Memory()
}
