package lucky.service

import android.content.Intent
import android.os.Binder
import android.os.IBinder
import lucky.service.core.luckyRuntime

class LuckyService : BaseService() {
    private val host = ServiceHost(this, this, "LuckyService")

    private val runtime = luckyRuntime {
        with(host) { runRuntime() }
    }

    override fun onCreate() {
        super.onCreate()

        host.onCreate(runtime)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        host.onStartCommand()

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder {
        return Binder()
    }

    override fun onDestroy() {
        host.onDestroy()

        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)

        runtime.requestGc()
    }
}
