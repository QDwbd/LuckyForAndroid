package lucky.service.remote

import lucky.core.Mihomo
import lucky.core.model.*
import com.github.kr328.kaidl.BinderInterface

@BinderInterface
interface ILuckyManager {
    fun queryTunnelState(): TunnelState
    fun queryDashboard(): String
    fun queryConnections(): String
    fun closeConnection(id: String): Boolean
    fun queryProxyGroupNames(excludeNotSelectable: Boolean): List<String>
    fun queryProxyGroup(name: String, proxySort: ProxySort): ProxyGroup
    fun queryProviders(): ProviderList

    fun patchSelector(group: String, name: String): Boolean

    suspend fun healthCheck(group: String)
    suspend fun updateProvider(type: Provider.Type, name: String)

    fun closeAllConnections(): Int
    fun flushDnsCache()
    fun queryDns(name: String, type: String): String
    fun queryRules(keyword: String, offset: Int, limit: Int): String
    fun queryMemory(): Long

    suspend fun updateGeoDatabases()

    fun queryOverride(slot: Mihomo.OverrideSlot): ConfigurationOverride
    fun patchOverride(slot: Mihomo.OverrideSlot, configuration: ConfigurationOverride)
    fun clearOverride(slot: Mihomo.OverrideSlot)

    fun setLogObserver(observer: ILogObserver?)
}