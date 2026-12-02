package com.github.lucky.clash.service.util

import okhttp3.OkHttpClient

/**
 * Parsed `subscription-userinfo` response header: traffic counters in bytes
 * and `expire` as epoch milliseconds. Every field is 0 when absent or malformed,
 * so a broken header can never crash the caller (previously `info[1]` was
 * accessed without a size check).
 */
data class SubscriptionInfo(
    val upload: Long = 0,
    val download: Long = 0,
    val total: Long = 0,
    val expire: Long = 0,
)

/**
 * Shared client for subscription fetches. A single instance reuses one
 * connection pool and dispatcher for the whole process instead of building
 * a new pool (and its idle threads) per profile update.
 */
val subscriptionClient: OkHttpClient by lazy { OkHttpClient() }

fun parseSubscriptionUserinfo(userinfo: String?): SubscriptionInfo {
    if (userinfo.isNullOrBlank()) return SubscriptionInfo()

    var upload = 0L
    var download = 0L
    var total = 0L
    var expire = 0L

    for (flag in userinfo.split(";")) {
        val parts = flag.split("=", limit = 2)
        val key = parts.getOrNull(0)?.trim().orEmpty()
        val value = parts.getOrNull(1)?.trim().orEmpty()
        if (value.isEmpty()) continue

        when (key) {
            "upload" -> upload = value.toLongOrNull() ?: 0L
            "download" -> download = value.toLongOrNull() ?: 0L
            "total" -> total = value.toLongOrNull() ?: 0L
            "expire" -> expire = ((value.toDoubleOrNull() ?: 0.0) * 1000).toLong()
        }
    }

    return SubscriptionInfo(upload, download, total, expire)
}
