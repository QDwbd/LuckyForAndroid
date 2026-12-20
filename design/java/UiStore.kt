package lucky.design.store

import android.content.Context
import lucky.common.store.Store
import lucky.common.store.asStoreProvider
import lucky.core.model.ProxySort
import lucky.design.model.AppInfoSort
import lucky.design.model.DarkMode
import lucky.design.model.FontSize
import lucky.design.model.ThemeColor

class UiStore(context: Context) {
    private val store = Store(
        context
            .getSharedPreferences(PREFERENCE_NAME, Context.MODE_PRIVATE)
            .asStoreProvider()
    )

    var enableVpn: Boolean by store.boolean(
        key = "enable_vpn",
        defaultValue = true
    )

    var darkMode: DarkMode by store.enum(
        key = "dark_mode",
        defaultValue = DarkMode.Auto,
        values = DarkMode.values()
    )

    var hideAppIcon: Boolean by store.boolean(
        key = "hide_app_icon",
        defaultValue = false
    )

    var proxyLine: Int by store.int(
        key = "proxy_line",
        defaultValue = 2
    )

    var proxySort: ProxySort by store.enum(
        key = "proxy_sort",
        defaultValue = ProxySort.Default,
        values = ProxySort.values()
    )

    var proxyLastGroup: String by store.string(
        key = "proxy_last_group",
        defaultValue = ""
    )

    var accessControlSort: AppInfoSort by store.enum(
        key = "access_control_sort",
        defaultValue = AppInfoSort.Label,
        values = AppInfoSort.values(),
    )

    var accessControlReverse: Boolean by store.boolean(
        key = "access_control_reverse",
        defaultValue = false
    )

    var accessControlSystemApp: Boolean by store.boolean(
        key = "access_control_system_app",
        defaultValue = false,
    )

    var themeColor: ThemeColor by store.enum(
        key = "theme_color",
        defaultValue = ThemeColor.Default,
        values = ThemeColor.values()
    )

    var fontSize: FontSize by store.enum(
        key = "font_size",
        defaultValue = FontSize.Standard,
        values = FontSize.values()
    )

    /** 自定义背景图透明度（百分比，0=不透明，100=全透明）。 */
    var backgroundTransparency: Int by store.int(
        key = "background_transparency",
        defaultValue = 60
    )

    var closeConnectionsOnSwitch: Boolean by store.boolean(
        key = "close_connections_on_switch",
        defaultValue = false
    )

    companion object {
        private const val PREFERENCE_NAME = "ui"
    }
}