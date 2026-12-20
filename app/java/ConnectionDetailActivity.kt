package lucky

import lucky.common.log.Log
import lucky.common.util.ticker
import lucky.core.model.ConnectionInfo
import lucky.design.ConnectionDetailDesign
import lucky.util.withLucky
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.serialization.builtins.ListSerializer
import java.util.concurrent.TimeUnit

/**
 * 连接详情：每秒 queryConnections 按 id 找，
 * 找不到显示已关闭并保留最后一次数据（打开时带列表页快照兜底）。
 */
class ConnectionDetailActivity : BaseActivity<ConnectionDetailDesign>() {

    private val connectionId: String
        get() = intent.getStringExtra(EXTRA_ID) ?: ""

    private var last: ConnectionInfo? = null

    override suspend fun main() {
        title = "连接详情"
        val design = ConnectionDetailDesign(this)
        setContentDesign(design)

        last = intent.getStringExtra(EXTRA_SNAPSHOT)?.let { snapshot ->
            runCatching {
                JSON.decodeFromString(ConnectionInfo.serializer(), snapshot)
            }.getOrNull()
        }
        last?.let { design.setConnection(it, closed = !it.active) }
            ?: design.setNotFound()

        val ticker = ticker(TimeUnit.SECONDS.toMillis(1))

        while (isActive) {
            try {
                select<Unit> {
                    events.onReceive {
                        when (it) {
                            Event.ActivityStart,
                            Event.LuckyStart,
                            Event.LuckyStop,
                            Event.ServiceRecreated -> design.fetch()
                            else -> Unit
                        }
                    }
                    design.requests.onReceive {
                        when (it) {
                            ConnectionDetailDesign.Request.CloseConnection -> {
                                close()
                                design.fetch()
                            }
                        }
                    }
                    if (activityStarted) {
                        ticker.onReceive {
                            design.fetch()
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Connection detail loop: $e", e)
            }
        }
    }

    private suspend fun close() {
        if (!luckyRunning || connectionId.isEmpty()) return
        try {
            withLucky { closeConnection(connectionId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Close connection: $e", e)
        }
    }

    private suspend fun ConnectionDetailDesign.fetch() {
        if (!luckyRunning) {
            last?.let { setConnection(it, closed = true) } ?: setNotFound()
            return
        }
        val connections = try {
            val json = withLucky { queryConnections() }
            JSON.decodeFromString(
                ListSerializer(ConnectionInfo.serializer()), json
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Connection detail: $e", e)
            last?.let { setConnection(it, closed = true) } ?: setNotFound()
            return
        }
        val found = connections.firstOrNull { it.id == connectionId }
        if (found != null) {
            last = found
            setConnection(found, closed = !found.active)
        } else {
            last?.let { setConnection(it, closed = true) } ?: setNotFound()
        }
    }

    companion object {
        const val EXTRA_ID = "connectionId"
        const val EXTRA_SNAPSHOT = "connectionSnapshot"
    }
}
