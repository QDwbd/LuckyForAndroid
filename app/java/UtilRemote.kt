package lucky.util

import android.os.DeadObjectException
import lucky.common.log.Log
import lucky.remote.Remote
import lucky.service.remote.ILuckyManager
import lucky.service.remote.IProfileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

suspend fun <T> withLucky(
    context: CoroutineContext = Dispatchers.IO,
    block: suspend ILuckyManager.() -> T
): T {
    while (true) {
        val remote = Remote.service.remote.get()
        val client = remote.lucky()

        try {
            return withContext(context) { client.block() }
        } catch (e: DeadObjectException) {
            Log.w("Remote services panic")

            Remote.service.remote.reset(remote)
        }
    }
}

suspend fun <T> withProfile(
    context: CoroutineContext = Dispatchers.IO,
    block: suspend IProfileManager.() -> T
): T {
    while (true) {
        val remote = Remote.service.remote.get()
        val client = remote.profile()

        try {
            return withContext(context) { client.block() }
        } catch (e: DeadObjectException) {
            Log.w("Remote services panic")

            Remote.service.remote.reset(remote)
        }
    }
}
