package lucky.service.util

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel

// 只取消不等待：onDestroy 在主线程 join runtime 收尾（native reset 等）可能 ANR；
// runtime 之间由 LuckyRuntime 的 globalLock 串行化，不 join 也不会与下一代重叠
fun CoroutineScope.cancelScope() {
    cancel()
}
