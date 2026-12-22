package lucky

import lucky.common.util.intent
import lucky.core.Mihomo
import lucky.design.PolicyGroupsDesign
import lucky.design.util.showModeSwitchTips
import lucky.util.withLucky
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select

class PolicyActivity : BaseActivity<PolicyGroupsDesign>() {
    override suspend fun main() {
        val design = PolicyGroupsDesign(this, null)

        setContentDesign(design)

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
