package lucky.service.core.module

import android.app.Service
import lucky.common.constants.Intents
import lucky.common.log.Log
import lucky.core.Mihomo
import lucky.service.ProfileProcessor
import lucky.service.StatusProvider
import lucky.service.data.ImportedDao
import lucky.service.data.SelectionDao
import lucky.service.store.ServiceStore
import lucky.service.util.importedDir
import lucky.service.util.sendLuckyStarted
import lucky.service.util.sendProfileLoaded
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.selects.select
import java.util.*

class ConfigurationModule(service: Service) : Module<ConfigurationModule.LoadException>(service) {
    data class LoadException(val message: String)

    override val critical: Boolean = true

    private val store = ServiceStore(service)
    private val reload = Channel<Unit>(Channel.CONFLATED)

    override suspend fun run() {
        val broadcasts = receiveBroadcast {
            addAction(Intents.ACTION_PROFILE_CHANGED)
            addAction(Intents.ACTION_OVERRIDE_CHANGED)
        }

        var loaded: UUID? = null

        reload.trySend(Unit)

        while (true) {
            val changed: UUID? = select {
                broadcasts.onReceive {
                    if (it.action == Intents.ACTION_PROFILE_CHANGED)
                        it.getStringExtra(Intents.EXTRA_UUID)?.let { uuid ->
                            runCatching { UUID.fromString(uuid) }.getOrNull()
                        }
                    else
                        null
                }
                reload.onReceive {
                    null
                }
            }

            try {
                val current = store.activeProfile
                    ?: throw NullPointerException("No profile selected")

                if (current == loaded && changed != null && changed != loaded)
                    continue

                loaded = current

                val active = ImportedDao().queryByUUID(current)
                    ?: throw NullPointerException("No profile selected")

                // 持 profileLock 加载：与配置原子替换互斥，不会读到替换一半的目录
                ProfileProcessor.profileLock.withLock {
                    ProfileProcessor.recoverImported(service, active.uuid)

                    Mihomo.load(service.importedDir.resolve(active.uuid.toString())).await()
                }

                val remove = SelectionDao().querySelections(active.uuid)
                    .filterNot { Mihomo.patchSelector(it.proxy, it.selected) }
                    .map { it.proxy }

                SelectionDao().removeSelections(active.uuid, remove)

                StatusProvider.currentProfile = active.name

                // Started 只由 owner 加载成功后发，广播与真实状态一致
                service.sendLuckyStarted()
                service.sendProfileLoaded(current)

                Log.d("Profile ${active.name} loaded")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                return enqueueEvent(LoadException(e.message ?: "Unknown"))
            }
        }
    }
}