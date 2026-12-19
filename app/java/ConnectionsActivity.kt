package lucky

import lucky.common.log.Log
import lucky.common.util.intent
import lucky.common.util.ticker
import lucky.core.model.ConnectionInfo
import lucky.design.ConnectionsDesign
import lucky.design.R
import lucky.util.withLucky
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.serialization.builtins.ListSerializer
import java.util.concurrent.TimeUnit

class ConnectionsActivity : BaseActivity<ConnectionsDesign>() {

    private val mode: String
        get() = intent.getStringExtra(EXTRA_MODE) ?: MODE_ALL
    private val filter: String
        get() = intent.getStringExtra(EXTRA_FILTER) ?: ""
    private val filterPolicy: String?
        get() = intent.getStringExtra(EXTRA_FILTER_POLICY)

    override suspend fun main() {
        val title = intent.getStringExtra(EXTRA_TITLE)
            ?: getString(R.string.connections)
        val design = ConnectionsDesign(this, title)

        setContentDesign(design)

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
                            is ConnectionsDesign.Request.CloseConnection -> {
                                close(it.id)
                                design.fetch()
                            }
                            is ConnectionsDesign.Request.OpenDetail -> {
                                startActivity(
                                    ConnectionDetailActivity::class.intent
                                        .putExtra(
                                            ConnectionDetailActivity.EXTRA_ID,
                                            it.info.id
                                        )
                                        .putExtra(
                                            ConnectionDetailActivity.EXTRA_SNAPSHOT,
                                            JSON.encodeToString(
                                                ConnectionInfo.serializer(),
                                                it.info
                                            )
                                        )
                                )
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
                Log.w("Connections loop: $e", e)
            }
        }
    }

    private suspend fun close(id: String) {
        if (!luckyRunning) return
        try {
            withLucky { closeConnection(id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Close connection: $e", e)
        }
    }

    private suspend fun ConnectionsDesign.fetch() {
        if (!luckyRunning) {
            setConnections(
                emptyList(),
                getString(R.string.connections_not_running)
            )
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
            Log.w("Connections: $e", e)
            setConnections(
                emptyList(),
                getString(R.string.connections_not_running)
            )
            return
        }
        setConnections(filterConnections(connections), null)
    }

    private fun filterConnections(
        connections: List<ConnectionInfo>
    ): List<ConnectionInfo> {
        return when (mode) {
            MODE_ACTIVE -> connections.filter { it.active }
            MODE_POLICY -> connections.filter { it.policy == filter }
            MODE_RULE -> connections.filter {
                it.rulePayload.ifEmpty { it.rule } == filter &&
                    (filterPolicy == null || it.policy == filterPolicy)
            }
            MODE_HOST -> connections.filter { it.host == filter }
            else -> connections
        }
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_MODE = "mode"
        const val EXTRA_FILTER = "filter"
        const val EXTRA_FILTER_POLICY = "filterPolicy"

        const val MODE_ALL = "all"
        const val MODE_ACTIVE = "active"
        const val MODE_POLICY = "policy"
        const val MODE_RULE = "rule"
        const val MODE_HOST = "host"

    }
}
