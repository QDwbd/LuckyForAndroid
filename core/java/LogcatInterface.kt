package lucky.core.bridge

import androidx.annotation.Keep

@Keep
interface LogcatInterface {
    // 返回 false 表示订阅已取消，Go 侧据此退订
    fun received(jsonPayload: String): Boolean
}