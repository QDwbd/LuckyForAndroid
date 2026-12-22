package lucky.service.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel

fun CoroutineScope.cancelScope() {
    cancel()
}
