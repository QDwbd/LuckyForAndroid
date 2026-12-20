package lucky.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ConnectionInfo(
    val id: String = "",
    val host: String = "",
    val destination: String = "",
    val source: String = "",
    val network: String = "",
    val type: String = "",
    val rule: String = "",
    val rulePayload: String = "",
    val policy: String = "",
    val chains: List<String> = emptyList(),
    val upload: Long = 0,
    val download: Long = 0,
    val start: Long = 0,
    val active: Boolean = false,
    val process: String = "",
)
