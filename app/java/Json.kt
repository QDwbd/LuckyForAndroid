package lucky

import kotlinx.serialization.json.Json

/** 工具页解析内核 JSON 共用：忽略未知字段，内核加字段不崩。 */
val JSON = Json { ignoreUnknownKeys = true }
