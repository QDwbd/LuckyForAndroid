package lucky.service.core

import lucky.common.log.Log
import lucky.core.Mihomo
import lucky.service.core.module.Module
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val globalLock = Mutex()

interface LuckyRuntimeScope {
    fun <E, T : Module<E>> install(module: T): T
}

interface LuckyRuntime {
    fun launch()
    fun requestGc()
}

fun CoroutineScope.luckyRuntime(block: suspend LuckyRuntimeScope.() -> Unit): LuckyRuntime {
    return object : LuckyRuntime {
        override fun launch() {
            launch(Dispatchers.IO) {
                globalLock.withLock {
                    Log.d("LuckyRuntime: initialize")

                    try {
                        Mihomo.reset()
                        Mihomo.clearOverride(Mihomo.OverrideSlot.Session)

                        supervisorScope {
                            val runtimeScope = this

                            val scope = object : LuckyRuntimeScope {
                                override fun <E, T : Module<E>> install(module: T): T {
                                    runtimeScope.launch(Dispatchers.Default) {
                                        module.execute()
                                    }

                                    return module
                                }
                            }

                            scope.block()

                            cancel()
                        }
                    } finally {
                        withContext(NonCancellable) {
                            Mihomo.reset()
                            Mihomo.clearOverride(Mihomo.OverrideSlot.Session)

                            Log.d("LuckyRuntime: destroyed")
                        }
                    }
                }
            }
        }

        override fun requestGc() {
            Mihomo.forceGc()
        }
    }
}
