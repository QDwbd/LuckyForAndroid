package lucky.design

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import lucky.design.databinding.DesignSettingsCommonBinding
import lucky.design.model.Behavior
import lucky.design.model.DarkMode
import lucky.design.model.FontSize
import lucky.design.model.ThemeColor
import lucky.design.preference.*
import lucky.design.store.UiStore
import lucky.design.util.BackgroundImage
import lucky.design.util.applyFrom
import lucky.design.util.dp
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
    private val onBackgroundTransparencyChange: () -> Unit = {},
) : Design<AppSettingsDesign.Request>(context) {
    enum class Request {
        ReCreateAllActivities, PickBackground, ClearBackground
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

            clickable(
                title = R.string.background_image,
                icon = R.drawable.ic_outline_folder,
                summary = if (BackgroundImage.exists(context)) {
                    R.string.background_image_set
                } else {
                    R.string.background_image_unset
                }
            ) {
                clicked {
                    requests.trySend(Request.PickBackground)
                }
            }

            // 背景透明度滑杆：拖动实时生效并保存
            root.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(72), dp(8), dp(24), dp(8))
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )

                val header = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val valueText = TextView(context).apply {
                    text = "${uiStore.backgroundTransparency}%"
                    textSize = 14f
                }
                header.addView(TextView(context).apply {
                    text = context.getString(R.string.background_transparency)
                    textSize = 16f
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    )
                })
                header.addView(valueText)
                addView(header)

                addView(SeekBar(context).apply {
                    max = 100
                    progress = uiStore.backgroundTransparency.coerceIn(0, 100)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(
                            seekBar: SeekBar?, progress: Int, fromUser: Boolean
                        ) {
                            if (!fromUser) return
                            uiStore.backgroundTransparency = progress
                            valueText.text = "$progress%"
                            onBackgroundTransparencyChange()
                        }

                        override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                        override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                    })
                })
            })

            clickable(
                title = R.string.background_clear,
                summary = R.string.background_clear_summary
            ) {
                enabled = BackgroundImage.exists(context)
                clicked {
                    requests.trySend(Request.ClearBackground)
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