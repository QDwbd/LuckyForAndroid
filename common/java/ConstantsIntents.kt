package lucky.common.constants

import lucky.common.util.packageName

object Intents {
    // Public
    val ACTION_PROVIDE_URL = "$packageName.action.PROVIDE_URL"
    val ACTION_START_LUCKY = "$packageName.action.START_LUCKY"
    val ACTION_STOP_LUCKY = "$packageName.action.STOP_LUCKY"
    val ACTION_TOGGLE_LUCKY = "$packageName.action.TOGGLE_LUCKY"

    const val EXTRA_NAME = "name"

    // Self
    val ACTION_SERVICE_RECREATED = "$packageName.intent.action.LUCKY_RECREATED"
    val ACTION_LUCKY_STARTED = "$packageName.intent.action.LUCKY_STARTED"
    val ACTION_LUCKY_STOPPED = "$packageName.intent.action.LUCKY_STOPPED"
    val ACTION_LUCKY_REQUEST_STOP = "$packageName.intent.action.LUCKY_REQUEST_STOP"
    val ACTION_PROFILE_CHANGED = "$packageName.intent.action.PROFILE_CHANGED"
    val ACTION_PROFILE_UPDATE_COMPLETED = "$packageName.intent.action.PROFILE_UPDATE_COMPLETED"
    val ACTION_PROFILE_UPDATE_FAILED = "$packageName.intent.action.PROFILE_UPDATE_FAILED"
    val ACTION_PROFILE_REQUEST_UPDATE = "$packageName.intent.action.REQUEST_UPDATE"
    val ACTION_PROFILE_SCHEDULE_UPDATES = "$packageName.intent.action.SCHEDULE_UPDATES"
    val ACTION_PROFILE_LOADED = "$packageName.intent.action.PROFILE_LOADED"
    val ACTION_OVERRIDE_CHANGED = "$packageName.intent.action.OVERRIDE_CHANGED"

    const val EXTRA_STOP_REASON = "stop_reason"
    const val EXTRA_UUID = "uuid"
    const val EXTRA_FAIL_REASON = "fail_reason"
}