package lucky

import android.content.Context
import lucky.common.log.Log
import lucky.core.Mihomo
import lucky.core.model.ProxySort
import lucky.core.model.TunnelState
import lucky.design.PolicyGroupsDesign
import lucky.design.R
import lucky.util.withLucky
import kotlinx.coroutines.CancellationException

/**
 * 策略组列表刷新：MainActivity 的策略 Tab 与 PolicyActivity 共用。
 * luckyRunning 每次调用时现读（与原两处直接读 BaseActivity.luckyRunning 一致）。
 */
internal suspend fun refreshPolicyGroups(
    context: Context,
    design: PolicyGroupsDesign,
    luckyRunning: () -> Boolean,
) {
    try {
        val overrideMode = withLucky {
            queryOverride(Mihomo.OverrideSlot.Session).mode
        }
        design.setOverrideMode(overrideMode)

        if (!luckyRunning()) {
            design.setEmpty(context.getString(R.string.policy_not_running), true)
            return
        }

        val mode = withLucky { queryTunnelState().mode }
        if (mode == TunnelState.Mode.Direct) {
            // 直连不选节点；模式切换入口在右上角菜单里保留
            design.setEmpty(context.getString(R.string.policy_direct_tips), false)
            return
        }

        val names = withLucky { queryProxyGroupNames(false) }
        if (names.isEmpty()) {
            design.setEmpty(context.getString(R.string.policy_no_groups), true)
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
        design.setEmpty(context.getString(R.string.policy_no_groups), true)
    }
}
