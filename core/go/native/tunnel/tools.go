package tunnel

import (
	"github.com/metacubex/mihomo/component/resolver"
	"github.com/metacubex/mihomo/component/updater"
	"github.com/metacubex/mihomo/dns"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel/statistic"
)

// FlushDnsCache 清 fake-ip 映射与 DNS 缓存，不动系统 DNS 设置。
func FlushDnsCache() {
	if err := resolver.FlushFakeIP(); err != nil {
		log.Warnln("Flush fake-ip: %s", err.Error())
	}

	dns.FlushCacheWithDefaultResolver()
}

// UpdateGeoDatabases 按配置 geox-url 在线更新 GEO 数据库，错误原样回传。
func UpdateGeoDatabases() error {
	return updater.UpdateGeoDatabases()
}

func QueryMemory() uint64 {
	return statistic.DefaultManager.Memory()
}
