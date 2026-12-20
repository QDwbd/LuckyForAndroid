package lucky.core.util

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL

fun parseInetSocketAddress(address: String): InetSocketAddress {
    // IPv6 zone 地址如 [fe80::1%eth0]:80，URL/InetAddress 不认 zone，先剥掉
    val cleaned = address.replace(Regex("%[^\\]:/]+"), "")
    val url = URL("https://$cleaned")

    return InetSocketAddress(InetAddress.getByName(url.host), url.port)
}