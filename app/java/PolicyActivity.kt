package lucky

import lucky.common.log.Log
import lucky.common.util.intent
import lucky.core.Mihomo
import lucky.core.model.ProxySort
import lucky.core.model.TunnelState
import lucky.design.PolicyGroupsDesign
import lucky.design.R
import lucky.design.util.showModeSwitchTips
import lucky.util.withLucky
import kotlinx.coroutines.CancellationException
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
                        Event.ProfileChanged -> refresh(design)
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

                            refresh(design)
                        }
                    }
                }
            }
        }
    }

    private suspend fun refresh(design: PolicyGroupsDesign) {
        try {
            val overrideMode = withLucky {
                queryOverride(Mihomo.OverrideSlot.Session).mode
            }
            design.setOverrideMode(overrideMode)

            if (!luckyRunning) {
                design.setEmpty(getString(R.string.policy_not_running), true)
                return
            }

            val mode = withLucky { queryTunnelState().mode }
            if (mode == TunnelState.Mode.Direct) {
                // 直连不选节点；模式切换入口在右上角菜单里保留
                design.setEmpty(getString(R.string.policy_direct_tips), false)
                return
            }

            val names = withLucky { queryProxyGroupNames(false) }
            if (names.isEmpty()) {
                design.setEmpty(getString(R.string.policy_no_groups), true)
                return
            }

            val items = names.map { name ->
                val group = withLucky { queryProxyGroup(name, ProxySort.Default) }

                PolicyGroupsDesign.Item(
                    name = name,
                    type = group.type,
                    now = group.now,
                    icon = group.icon
                )
            }

            design.setGroups(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Policy refresh: $e", e)
            design.setEmpty(getString(R.string.policy_no_groups), true)
        }
    }
}
