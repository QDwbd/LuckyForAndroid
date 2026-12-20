package lucky.core.model

import kotlinx.serialization.Serializable

/**
 * 仪表盘统计：自服务启动累计，停止/重启清零。
 * policies 按流量降序（全部），rules 按命中降序（最多 20），hosts 按流量降序（最多 50）。
 */
@Serializable
data class DashboardStats(
    val totalConnections: Long = 0,
    val activeConnections: Long = 0,
    val uploadNow: Long = 0,
    val downloadNow: Long = 0,
    val uploadTotal: Long = 0,
    val downloadTotal: Long = 0,
    val policies: List<PolicyTraffic> = emptyList(),
    val rules: List<RuleHits> = emptyList(),
    val hosts: List<HostTraffic> = emptyList(),
)

@Serializable
data class PolicyTraffic(
    val name: String = "",
    val traffic: Long = 0,
)

@Serializable
data class RuleHits(
    val name: String = "",
    val policy: String = "",
    val count: Long = 0,
)

@Serializable
data class HostTraffic(
    val name: String = "",
    val traffic: Long = 0,
)
