package lucky.design.model

import java.util.*

data class LogFile(val fileName: String, val date: Date) {
    companion object {
        private val REGEX_FILE = Regex("lucky-(\\d+)\\.log")
        private const val FORMAT_FILE_NAME = "lucky-%d.log"

        fun parseFromFileName(fileName: String): LogFile? {
            val time = REGEX_FILE.matchEntire(fileName)?.groupValues?.get(1)?.toLongOrNull()
                ?: return null

            return LogFile(fileName, Date(time))
        }

        fun generate(): LogFile {
            val current = Date()
            val fileName = FORMAT_FILE_NAME.format(current.time)

            return LogFile(fileName, current)
        }
    }
}