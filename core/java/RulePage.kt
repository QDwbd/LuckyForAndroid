package lucky.core.model

import kotlinx.serialization.Serializable

/** 规则分页：total 为过滤后总数，rules 为当前页。 */
@Serializable
data class RulePage(
    val total: Int = 0,
    val rules: List<RuleItem> = emptyList(),
)

@Serializable
data class RuleItem(
    val type: String = "",
    val payload: String = "",
    val proxy: String = "",
)
