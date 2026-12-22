package lucky

import lucky.common.util.intent
import lucky.core.Mihomo
import lucky.design.PolicyGroupsDesign
import lucky.design.util.showModeSwitchTips
import lucky.util.withLucky
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select

/**
 * 策略第一层：策略组卡片列表。
 * 点卡片进 ProxyActivity（第二层，该组选节点）。
 * 底栏“策略”和工具页“代理模式”入口都进这里。
 */
class PolicyActivity : BaseActivity<PolicyGroupsDesign>() {
    override suspend fun main() {
        val design = PolicyGroupsDesign(this, null)

        setContentDesign(design)

        // 首次数据靠 onStart 发来的 ActivityStart 触发 refresh，
        // 从第二层返回时同样靠它刷新副标题（当前节点）
        while (isActive) {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        Event.ActivityStart,
                        Event.ServiceRecreated,
                        Event.LuckyStart,
                        Event.LuckyStop,
                        Event.ProfileLoaded,
                        Event.ProfileChanged -> refreshPolicyGroups(this@PolicyActivity, design) { luckyRunning }
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        is PolicyGroupsDesign.Request.OpenGroup ->
                            startActivity(
                                ProxyActivity::class.intent
                                    .putExtra(ProxyActivity.EXTRA_GROUP, it.name)
                            )
                        PolicyGroupsDesign.Request.OpenProfiles ->
                            startActivity(ProfilesActivity::class.intent)
                        is PolicyGroupsDesign.Request.PatchMode -> {
                            design.showModeSwitchTips()

                            withLucky {
                                val o = queryOverride(Mihomo.OverrideSlot.Session)

                                o.mode = it.mode

                                patchOverride(Mihomo.OverrideSlot.Session, o)
                            }

                            refreshPolicyGroups(this@PolicyActivity, design) { luckyRunning }
                        }
                    }
                }
            }
        }
    }
}
