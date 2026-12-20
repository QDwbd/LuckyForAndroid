package lucky.service.core.module

import android.net.ConnectivityManager
import android.os.ParcelFileDescriptor
import android.net.VpnService
import android.os.Build
import androidx.core.content.getSystemService
import lucky.core.Mihomo
import lucky.core.util.parseInetSocketAddress
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.security.SecureRandom

class TunModule(private val vpn: VpnService) : Module<Unit>(vpn) {
    data class TunDevice(
        val fd: Int,
        var stack: String,
        val gateway: String,
        val portal: String,
        val dns: String,
    )

    override val critical: Boolean = true

    private val connectivity = service.getSystemService<ConnectivityManager>()!!
    private val close = Channel<Unit>(Channel.CONFLATED)

    private fun queryUid(
        protocol: Int,
        source: InetSocketAddress,
        target: InetSocketAddress,
    ): Int {
        if (Build.VERSION.SDK_INT < 29)
            return -1

        return runCatching { connectivity.getConnectionOwnerUid(protocol, source, target) }
            .getOrElse { -1 }
    }

    override suspend fun run() {
        try {
            return close.receive()
        } finally {
            withContext(NonCancellable) {
                requestStop()
            }
        }
    }

    fun listenHttp(): InetSocketAddress? {
        val r = { 1 + random.nextInt(199) }
        val listenAt = "127.${r()}.${r()}.${r()}:0"
        val address = Mihomo.startHttp(listenAt)

        return address?.let(::parseInetSocketAddress)
    }

    fun attach(device: TunDevice) {
        try {
            Mihomo.startTun(
                fd = device.fd,
                stack = device.stack,
                gateway = device.gateway,
                portal = device.portal,
                dns = device.dns,
                markSocket = vpn::protect,
                querySocketUid = this::queryUid
            )
        } catch (e: Exception) {
            // startTun 失败时 fd 所有权还在我们手里，不关会泄漏并黑洞流量
            runCatching { ParcelFileDescriptor.adoptFd(device.fd).close() }

            throw e
        }
    }

    suspend fun close() {
        close.send(Unit)
    }

    companion object {
        private val random = SecureRandom()

        fun requestStop() {
            Mihomo.stopHttp()
            Mihomo.stopTun()
        }
    }
}