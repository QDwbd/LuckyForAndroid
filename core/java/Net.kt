package lucky.core.util

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL

fun parseInetSocketAddress(address: String): InetSocketAddress {

    val cleaned = address.replace(Regex("%[^\\]:/]+"), "")
    val url = URL("https://$cleaned")

    return InetSocketAddress(InetAddress.getByName(url.host), url.port)
}
