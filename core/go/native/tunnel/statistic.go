package tunnel

import "github.com/metacubex/mihomo/tunnel/statistic"

func ResetStatistic() {
	statistic.DefaultManager.ResetStatistic()
}

func Now() (up int64, down int64) {
	return statistic.DefaultManager.Now()
}

func Total() (up int64, down int64) {
	return statistic.DefaultManager.Total()
}

func QueryDashboard() *statistic.Dashboard {
	return statistic.DefaultManager.QueryDashboard()
}

func QueryConnections() []statistic.Connection {
	return statistic.DefaultManager.QueryConnections()
}

func CloseConnection(id string) bool {
	return statistic.DefaultManager.CloseConnection(id)
}
