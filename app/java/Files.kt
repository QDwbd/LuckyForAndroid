package lucky.util

import android.content.Context
import java.io.File

val Context.logsDir: File
    get() = cacheDir.resolve("logs")

val Context.luckyDir: File
    get() = filesDir.resolve("lucky")