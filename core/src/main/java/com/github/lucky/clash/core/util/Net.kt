package com.github.lucky.clash.core.util

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL

fun parseInetSocketAddress(address: String): InetSocketAddress {
    // Fast path: split "host:port" / "[v6]:port" by hand. Building a java.net.URL
    // per socket (this runs for every new socket) pays for protocol-handler
    // machinery just to split two fields. Any unexpected shape falls back to
    // the previous URL parsing so behaviour is unchanged.
    try {
        val host: String
        val port: Int
        if (address.startsWith("[")) {
            val end = address.indexOf(']')
            host = address.substring(1, end)
            port = address.substring(end + 2).toInt()
        } else {
            val sep = address.lastIndexOf(':')
            host = address.substring(0, sep)
            port = address.substring(sep + 1).toInt()
        }

        return InetSocketAddress(InetAddress.getByName(host), port)
    } catch (e: Exception) {
        val url = URL("https://$address")

        return InetSocketAddress(InetAddress.getByName(url.host), url.port)
    }
}
