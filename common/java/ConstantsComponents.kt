package lucky.common.constants

import android.content.ComponentName
import lucky.common.util.packageName

object Components {
    private const val componentsPackageName = "lucky"

    val MAIN_ACTIVITY = ComponentName(packageName, "$componentsPackageName.MainActivity")
    val PROPERTIES_ACTIVITY = ComponentName(packageName, "$componentsPackageName.PropertiesActivity")
}