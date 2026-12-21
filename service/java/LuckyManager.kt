package lucky.service

import android.content.Context
import lucky.common.log.Log
import lucky.core.Mihomo
import lucky.core.model.*
import lucky.service.data.Selection
import lucky.service.data.SelectionDao
import lucky.service.remote.ILuckyManager
import lucky.service.remote.ILogObserver
import lucky.service.store.ServiceStore
import lucky.service.util.sendOverrideChanged
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.ReceiveChannel

class LuckyManager(private val context: Context) : ILuckyManager,
    CoroutineScope by CoroutineScope(Dispatchers.IO) {
    private val store = ServiceStore(context)
    private var logReceiver: ReceiveChannel<LogMessage>? = null

    override fun queryTunnelState(): TunnelState {
        return Mihomo.queryTunnelState()
    }

    override fun queryDashboard(): String {
        return Mihomo.queryDashboardJson()
    }

    override fun queryConnections(): String {
        return Mihomo.queryConnectionsJson()
    }

    override fun closeConnection(id: String): Boolean {
        return Mihomo.closeConnection(id)
    }

    override fun queryProxyGroupNames(excludeNotSelectable: Boolean): List<String> {
        return Mihomo.queryGroupNames(excludeNotSelectable)
    }

    override fun queryProxyGroup(name: String, proxySort: ProxySort): ProxyGroup {
        return Mihomo.queryGroup(name, proxySort)
    }

    override fun queryProviders(): ProviderList {
        return ProviderList(Mihomo.queryProviders())
    }

    override fun closeAllConnections(): Int {
        return Mihomo.closeAllConnections()
    }

    override fun flushDnsCache() {
        Mihomo.flushDnsCache()
    }

    override fun queryMemory(): Long {
        return Mihomo.queryMemory()
    }

    override suspend fun delayTest(name: String, url: String, timeoutMs: Int): Int {
        return withContext(Dispatchers.IO) { Mihomo.delayTest(name, url, timeoutMs) }
    }

    override fun resetSelector(name: String): Boolean {
        return Mihomo.resetSelector(name).also {
            if (it) {
                val current = store.activeProfile ?: return@also
                runCatching { SelectionDao().removeSelected(current, name) }
            }
        }
    }

    override fun queryProxyDetail(name: String): String? {
        return Mihomo.queryProxyDetailJson(name)
    }

    override suspend fun updateGeoDatabases() {
        return Mihomo.updateGeoDatabases().await()
    }

    override fun queryOverride(slot: Mihomo.OverrideSlot): ConfigurationOverride {
        return Mihomo.queryOverride(slot)
    }

    override fun patchSelector(group: String, name: String): Boolean {
        return Mihomo.patchSelector(group, name).also {
            val current = store.activeProfile ?: return@also

            runCatching {
                if (it) {
                    SelectionDao().setSelected(Selection(current, group, name))
                } else {
                    SelectionDao().removeSelected(current, group)
                }
            }
        }
    }

    override fun patchOverride(slot: Mihomo.OverrideSlot, configuration: ConfigurationOverride) {
        Mihomo.patchOverride(slot, configuration)

        context.sendOverrideChanged()
    }

    override fun clearOverride(slot: Mihomo.OverrideSlot) {
        Mihomo.clearOverride(slot)

        context.sendOverrideChanged()
    }

    override suspend fun healthCheck(group: String) {
        return Mihomo.healthCheck(group).await()
    }

    override suspend fun updateProvider(type: Provider.Type, name: String) {
        return Mihomo.updateProvider(type, name).await()
    }

    override fun setLogObserver(observer: ILogObserver?) {
        synchronized(this) {
            logReceiver?.apply {
                cancel()

                Mihomo.forceGc()
            }
            logReceiver = null

            if (observer != null) {
                logReceiver = Mihomo.subscribeLogcat().also { c ->
                    launch {
                        try {
                            while (isActive) {
                                observer.newItem(c.receive())
                            }
                        } catch (e: CancellationException) {
                            // intended behavior
                            // ignore
                        } catch (e: Exception) {
                            Log.w("UI crashed", e)
                        } finally {
                            withContext(NonCancellable) {
                                c.cancel()

                                Mihomo.forceGc()
                            }
                        }
                    }
                }
            }
        }
    }
}