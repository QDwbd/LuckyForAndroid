package lucky.core

import lucky.common.log.Log
import lucky.core.bridge.*
import lucky.core.model.*
import lucky.core.util.parseInetSocketAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.InetSocketAddress

object Mihomo {
    enum class OverrideSlot {
        Persist, Session
    }

    private val ConfigurationOverrideJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    private val CoerceJson = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun reset() {
        Bridge.nativeReset()
    }

    fun forceGc() {
        Bridge.nativeForceGc()
    }

    fun queryTunnelState(): TunnelState {
        val json = Bridge.nativeQueryTunnelState()

        return CoerceJson.decodeFromString(TunnelState.serializer(), json)
    }

    fun queryTrafficNow(): Traffic {
        return Bridge.nativeQueryTrafficNow()
    }

    fun queryTrafficTotal(): Traffic {
        return Bridge.nativeQueryTrafficTotal()
    }

    fun queryDashboardJson(): String {
        return Bridge.nativeQueryDashboard()
    }

    fun queryConnectionsJson(): String {
        return Bridge.nativeQueryConnections()
    }

    fun closeConnection(id: String): Boolean {
        return Bridge.nativeCloseConnection(id)
    }

    fun notifyDnsChanged(dns: List<String>) {
        Bridge.nativeNotifyDnsChanged(dns.toSet().joinToString(separator = ","))
    }

    fun notifyTimeZoneChanged(name: String, offset: Int) {
        Bridge.nativeNotifyTimeZoneChanged(name, offset)
    }

    fun notifyInstalledAppsChanged(uids: List<Pair<Int, String>>) {
        val uidList = uids.joinToString(separator = ",") { "${it.first}:${it.second}" }

        Bridge.nativeNotifyInstalledAppChanged(uidList)
    }

    fun startTun(
        fd: Int,
        stack: String,
        gateway: String,
        portal: String,
        dns: String,
        markSocket: (Int) -> Boolean,
        querySocketUid: (protocol: Int, source: InetSocketAddress, target: InetSocketAddress) -> Int
    ) {
        val started = Bridge.nativeStartTun(fd, stack, gateway, portal, dns, object : TunInterface {
            override fun markSocket(fd: Int) {
                if (!markSocket(fd))
                    Log.w("protect socket $fd failed, traffic may loop into TUN")
            }

            override fun querySocketUid(protocol: Int, source: String, target: String): Int {

                return runCatching {
                    querySocketUid(
                        protocol,
                        parseInetSocketAddress(source),
                        parseInetSocketAddress(target)
                    )
                }.getOrElse { -1 }
            }
        })

        if (!started) {
            throw IllegalStateException("startTun failed")
        }
    }

    fun stopTun() {
        Bridge.nativeStopTun()
    }

    fun startHttp(listenAt: String): String? {
        return Bridge.nativeStartHttp(listenAt)
    }

    fun stopHttp() {
        Bridge.nativeStopHttp()
    }

    fun queryGroupNames(excludeNotSelectable: Boolean): List<String> {
        val names = Json.Default.decodeFromString(
            JsonArray.serializer(),
            Bridge.nativeQueryGroupNames(excludeNotSelectable)
        )

        return names.map {
            require(it.jsonPrimitive.isString)

            it.jsonPrimitive.content
        }
    }

    fun queryGroup(name: String, sort: ProxySort): ProxyGroup {
        return Bridge.nativeQueryGroup(name, sort.name)
            ?.let { CoerceJson.decodeFromString(ProxyGroup.serializer(), it) }
            ?: ProxyGroup(Proxy.Type.Unknown, emptyList(), "")
    }

    fun healthCheck(name: String): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeHealthCheck(this, name)
        }
    }

    fun patchSelector(selector: String, name: String): Boolean {
        return Bridge.nativePatchSelector(selector, name)
    }

    fun fetchAndValid(
        path: File,
        url: String,
        force: Boolean,
        reportStatus: (FetchStatus) -> Unit
    ): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeFetchAndValid(
                object : FetchCallback {
                    override fun report(statusJson: String) {
                        runCatching {
                            reportStatus(
                                CoerceJson.decodeFromString(
                                    FetchStatus.serializer(),
                                    statusJson
                                )
                            )
                        }.onFailure {
                            Log.w("Decode fetch status failed: ${it.javaClass.simpleName}")
                        }
                    }

                    override fun complete(error: String?) {
                        if (error != null)
                            completeExceptionally(LuckyException(error))
                        else
                            complete(Unit)
                    }
                },
                path.absolutePath,
                url,
                force
            )
        }
    }

    fun load(path: File): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeLoad(this, path.absolutePath)
        }
    }

    fun queryProviders(): List<Provider> {
        val providers =
            CoerceJson.decodeFromString(JsonArray.serializer(), Bridge.nativeQueryProviders())

        return List(providers.size) {
            CoerceJson.decodeFromJsonElement(Provider.serializer(), providers[it])
        }
    }

    fun updateProvider(type: Provider.Type, name: String): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeUpdateProvider(this, type.toString(), name)
        }
    }

    fun closeAllConnections(): Int {
        return Bridge.nativeCloseAllConnections()
    }

    fun flushDnsCache() {
        Bridge.nativeFlushDnsCache()
    }

    fun updateGeoDatabases(): CompletableDeferred<Unit> {
        return CompletableDeferred<Unit>().apply {
            Bridge.nativeUpdateGeoDatabases(this)
        }
    }

    fun delayTest(name: String, url: String = "", timeoutMs: Int = 5000): Int {
        return Bridge.nativeDelayTest(name, url, timeoutMs)
    }

    fun resetSelector(name: String): Boolean {
        return Bridge.nativeResetSelector(name)
    }

    fun queryProxyDetailJson(name: String): String? {
        return Bridge.nativeQueryProxyDetail(name)
    }

    fun queryMemory(): Long {
        return Bridge.nativeQueryMemory()
    }

    fun queryOverride(slot: OverrideSlot): ConfigurationOverride {
        val raw = Bridge.nativeReadOverride(slot.ordinal)

        return try {
            val decoded = ConfigurationOverrideJson.decodeFromString(
                ConfigurationOverride.serializer(),
                raw
            )

            val known = ConfigurationOverride.serializer().descriptor.let { descriptor ->
                (0 until descriptor.elementsCount).map { descriptor.getElementName(it) }.toSet()
            }
            val unknown = ConfigurationOverrideJson.parseToJsonElement(raw)
                .jsonObject.filterKeys { it !in known }

            if (unknown.isNotEmpty())
                decoded.preservedJson = JsonObject(unknown).toString()

            decoded
        } catch (e: Exception) {

            Log.w("Decode override failed, keep original: ${e.javaClass.simpleName}")

            ConfigurationOverride(decodeFailed = true)
        }
    }

    fun patchOverride(slot: OverrideSlot, configuration: ConfigurationOverride) {
        if (configuration.decodeFailed) {
            Log.w("Refuse to overwrite override that failed to decode")

            return
        }

        val encoded = ConfigurationOverrideJson.encodeToJsonElement(
            ConfigurationOverride.serializer(),
            configuration
        ).jsonObject.toMutableMap()

        encoded.remove("lucky-decode-failed")
        encoded.remove("lucky-preserved-json")

        configuration.preservedJson?.also { preserved ->
            runCatching {
                ConfigurationOverrideJson.parseToJsonElement(preserved).jsonObject
                    .forEach { (key, value) -> if (key !in encoded) encoded[key] = value }
            }
        }

        Bridge.nativeWriteOverride(
            slot.ordinal,
            JsonObject(encoded).toString()
        )
    }

    fun clearOverride(slot: OverrideSlot) {
        Bridge.nativeClearOverride(slot.ordinal)
    }

    @Volatile
    private var logcatChannel: Channel<LogMessage>? = null

    fun subscribeLogcat(): ReceiveChannel<LogMessage> {
        return Channel<LogMessage>(32).apply {
            logcatChannel = this
            invokeOnClose {

                if (logcatChannel === this) {
                    logcatChannel = null
                    Bridge.nativeUnsubscribeLogcat()
                }
            }
            Bridge.nativeSubscribeLogcat(object : LogcatInterface {
                override fun received(jsonPayload: String): Boolean {

                    val message = runCatching {
                        CoerceJson.decodeFromString(LogMessage.serializer(), jsonPayload)
                    }.getOrNull() ?: return true

                    return !trySend(message).isClosed
                }
            })
        }
    }
}
