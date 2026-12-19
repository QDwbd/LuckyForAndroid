package lucky

import lucky.common.log.Log
import lucky.common.util.ticker
import lucky.core.bridge.Bridge
import lucky.core.model.DashboardStats
import lucky.core.model.TunnelState
import lucky.design.KernelStatusDesign
import lucky.design.MainDesign
import lucky.design.R
import lucky.util.withLucky
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.util.concurrent.TimeUnit

class KernelStatusActivity : BaseActivity<KernelStatusDesign>() {
    private var refreshing = false

    override suspend fun main() {
        val design = KernelStatusDesign(this)
        setContentDesign(design)

        launch { design.refresh() }

        val ticker = ticker(TimeUnit.SECONDS.toMillis(2))

        while (isActive) {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        Event.LuckyStart, Event.LuckyStop, Event.ActivityStart ->
                            launch { design.refresh() }
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        KernelStatusDesign.Request.Refresh ->
                            launch { design.refresh() }
                    }
                }
                if (activityStarted) {
                    ticker.onReceive {
                        launch { design.refresh() }
                    }
                }
            }
        }
    }

    private suspend fun KernelStatusDesign.refresh() {
        if (refreshing) return
        refreshing = true
        try {
            refreshInternal()
        } finally {
            refreshing = false
        }
    }

    private suspend fun KernelStatusDesign.refreshInternal() {
        val version = runCatching {
            Bridge.nativeCoreVersion().replace("_", "-")
        }.getOrDefault(getString(R.string.tool_unknown))

        if (!luckyRunning) {
            val notRunning = getString(R.string.kernel_not_running)
            setStatus(version, notRunning, notRunning, notRunning)
            return
        }

        try {
            val mode = withLucky { queryTunnelState() }.mode
            val memory = withLucky { queryMemory() }
            val dashboard = try {
                JSON.decodeFromString(
                    DashboardStats.serializer(),
                    withLucky { queryDashboard() }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Kernel dashboard: $e", e)
                null
            }

            setStatus(
                versionText = version,
                modeText = getString(
                    when (mode) {
                        TunnelState.Mode.Direct -> R.string.direct_mode
                        TunnelState.Mode.Global -> R.string.global_mode
                        TunnelState.Mode.Rule -> R.string.rule_mode
                        else -> R.string.tool_unknown
                    }
                ),
                memoryText = MainDesign.formatBytes(memory),
                connectionsText = dashboard?.activeConnections?.toString()
                    ?: getString(R.string.tool_unknown),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Kernel status: $e", e)
            val notRunning = getString(R.string.kernel_not_running)
            setStatus(version, notRunning, notRunning, notRunning)
        }
    }

}
