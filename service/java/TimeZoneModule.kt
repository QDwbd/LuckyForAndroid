package lucky.service.core.module

import android.app.Service
import android.content.Intent
import lucky.core.Mihomo
import java.util.*

class TimeZoneModule(service: Service) : Module<Unit>(service) {
    override suspend fun run() {
        val timeZones = receiveBroadcast {
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }

        while (true) {
            val timeZone = TimeZone.getDefault()

            Mihomo.notifyTimeZoneChanged(timeZone.id, timeZone.getOffset(System.currentTimeMillis()) / 1000)

            timeZones.receive()
        }
    }
}
