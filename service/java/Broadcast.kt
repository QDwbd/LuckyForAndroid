package lucky.service.util

import android.content.Context
import android.content.Intent
import lucky.common.constants.Intents
import lucky.common.constants.Permissions
import java.util.*

// 异常信息里可能带完整订阅 URL（含 token），进通知/广播/logcat 前先脱敏
fun String?.sanitizeUrls(): String? =
    this?.replace(Regex("""(https?|content)://[^\s"']+"""), "$1://***")

fun Context.sendBroadcastSelf(intent: Intent) {
    sendBroadcast(
        intent.setPackage(this.packageName),
        Permissions.RECEIVE_SELF_BROADCASTS
    )
}

fun Context.sendProfileChanged(uuid: UUID) {
    val intent = Intent(Intents.ACTION_PROFILE_CHANGED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())

    sendBroadcastSelf(intent)
}

fun Context.sendProfileLoaded(uuid: UUID) {
    val intent = Intent(Intents.ACTION_PROFILE_LOADED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())

    sendBroadcastSelf(intent)
}

fun Context.sendProfileUpdateCompleted(uuid: UUID) {
    val intent = Intent(Intents.ACTION_PROFILE_UPDATE_COMPLETED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())

    sendBroadcastSelf(intent)
}

fun Context.sendProfileUpdateFailed(uuid: UUID, reason: String) {
    val intent = Intent(Intents.ACTION_PROFILE_UPDATE_FAILED)
        .putExtra(Intents.EXTRA_UUID, uuid.toString())
        .putExtra(Intents.EXTRA_FAIL_REASON, reason.sanitizeUrls())

    sendBroadcastSelf(intent)
}

fun Context.sendOverrideChanged() {
    val intent = Intent(Intents.ACTION_OVERRIDE_CHANGED)

    sendBroadcastSelf(intent)
}

fun Context.sendServiceRecreated() {
    sendBroadcastSelf(Intent(Intents.ACTION_SERVICE_RECREATED))
}

fun Context.sendLuckyStarted() {
    sendBroadcastSelf(Intent(Intents.ACTION_LUCKY_STARTED))
}

fun Context.sendLuckyStopped(reason: String?) {
    sendBroadcastSelf(
        Intent(Intents.ACTION_LUCKY_STOPPED).putExtra(
            Intents.EXTRA_STOP_REASON,
            reason.sanitizeUrls()
        )
    )
}
