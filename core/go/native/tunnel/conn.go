package tunnel

import "github.com/metacubex/mihomo/tunnel/statistic"

// CloseAllConnections 关闭全部活跃连接，返回关闭条数。
func CloseAllConnections() int {
	count := 0

	statistic.DefaultManager.Range(func(c statistic.Tracker) bool {
		_ = c.Close()
		count++

		return true
	})

	return count
}

func closeConnByGroup(name string) {
	statistic.DefaultManager.Range(func(c statistic.Tracker) bool {
		for _, chain := range c.Chains() {
			if chain == name {
				_ = c.Close()
				break
			}
		}

		return true
	})
}
