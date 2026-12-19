package lucky.core.bridge

import androidx.annotation.Keep

@Keep
class LuckyException(msg: String) : IllegalArgumentException(msg)