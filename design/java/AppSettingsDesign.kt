package lucky.design

import android.content.Context
import android.view.View
import lucky.design.databinding.DesignSettingsCommonBinding
import lucky.design.model.Behavior
import lucky.design.model.DarkMode
import lucky.design.model.FontSize
import lucky.design.model.ThemeColor
import lucky.design.preference.*
import lucky.design.store.UiStore
import lucky.design.util.applyFrom
import lucky.design.util.bindAppBarElevation
import lucky.design.util.layoutInflater
import lucky.design.util.root
import lucky.service.store.ServiceStore

class AppSettingsDesign(
    context: Context,
    uiStore: UiStore,
    srvStore: ServiceStore,
    behavior: Behavior,
    running: Boolean,
    onHideIconChange: (hide: Boolean) -> Unit,
) : Design<AppSettingsDesign.Request>(context) {
    enum class Request {
        ReCreateAllActivities
    }

    private val binding = DesignSettingsCommonBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    init {
        binding.surface = surface

        binding.activityBarLayout.applyFrom(context)

        binding.scrollRoot.bindAppBarElevation(binding.activityBarLayout)

        val screen = preferenceScreen(context) {
            category(R.string.behavior)

            switch(
                value = behavior::autoRestart,
                icon = R.drawable.ic_baseline_restore,
                title = R.string.auto_restart,
                summary = R.string.allow_lucky_auto_restart,
            )

            category(R.string.interface_)

            selectableList(
                value = uiStore::darkMode,
                values = DarkMode.values(),
                valuesText = arrayOf(
                    R.string.follow_system_android_10,
                    R.string.always_light,
                    R.string.always_dark
                ),
                icon = R.drawable.ic_baseline_brightness_4,
                title = R.string.dark_mode
            ) {
                listener = OnChangedListener {
                    requests.trySend(Request.ReCreateAllActivities)
                }
            }

            selectableList(
                value = uiStore::themeColor,
                values = ThemeColor.values(),
                valuesText = arrayOf(
                    R.string.theme_default, R.string.theme_purple, R.string.theme_blue,
                    R.string.theme_green, R.string.theme_orange, R.string.theme_pink,
                    R.string.theme_teal
                ),
                title = R.string.theme_color
            ) {
                listener = OnChangedListener {
                    requests.trySend(Request.ReCreateAllActivities)
                }
            }

            selectableList(
                value = uiStore::fontSize,
                values = FontSize.values(),
                valuesText = arrayOf(
                    R.string.font_small, R.string.font_standard,
                    R.string.font_large, R.string.font_extra_large
                ),
                title = R.string.font_size
            ) {
                listener = OnChangedListener {
                    requests.trySend(Request.ReCreateAllActivities)
                }
            }

            switch(
                value = uiStore::hideAppIcon,
                icon = R.drawable.ic_baseline_hide,
                title = R.string.hide_app_icon_title,
                summary = R.string.hide_app_icon_desc,
            ) {
                listener = OnChangedListener {
                    onHideIconChange(uiStore::hideAppIcon.get())
                }
            }

            category(R.string.behavior)

            switch(
                value = uiStore::closeConnectionsOnSwitch,
                title = R.string.close_on_switch,
                summary = R.string.close_on_switch_summary,
            )

            category(R.string.service)

            switch(
                value = srvStore::dynamicNotification,
                icon = R.drawable.ic_baseline_domain,
                title = R.string.show_traffic,
                summary = R.string.show_traffic_summary
            ) {
                enabled = !running
            }
        }

        binding.content.addView(screen.root)
    }
}