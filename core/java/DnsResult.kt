package lucky.core.model

import kotlinx.serialization.Serializable

/** DNS 查询结果：status 为 DNS RCODE，error 非空表示查询失败。 */
@Serializable
data class DnsResult(
    val status: Int = 0,
    val answers: List<DnsAnswer> = emptyList(),
    val error: String? = null,
)

@Serializable
data class DnsAnswer(
    val name: String = "",
    val type: String = "",
    val ttl: Long = 0,
    val data: String = "",
)
