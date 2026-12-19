package lucky

import lucky.core.Mihomo
import lucky.design.OverrideSettingsDesign
import lucky.design.util.requestResetConfirm
import lucky.util.withLucky
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select

class OverrideSettingsActivity : BaseActivity<OverrideSettingsDesign>() {
    override suspend fun main() {
        val configuration = withLucky { queryOverride(Mihomo.OverrideSlot.Persist) }

        defer {
            withLucky {
                patchOverride(Mihomo.OverrideSlot.Persist, configuration)
            }
        }

        val design = OverrideSettingsDesign(
            this,
            configuration
        )

        setContentDesign(design)

        while (isActive) {
            select<Unit> {
                events.onReceive {

                }
                design.requests.onReceive {
                    when (it) {
                        OverrideSettingsDesign.Request.ResetOverride -> {
                            if (design.requestResetConfirm()) {
                                defer {
                                    withLucky {
                                        clearOverride(Mihomo.OverrideSlot.Persist)
                                    }
                                }

                                finish()
                            }
                        }
                    }
                }
            }
        }
    }
}