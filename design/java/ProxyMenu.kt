package lucky.design.component

import android.content.Context
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.PopupMenu
import lucky.core.model.ProxySort
import lucky.core.model.TunnelState
import lucky.design.ProxyDesign
import lucky.design.R
import lucky.design.store.UiStore
import lucky.design.util.checkModeItem
import lucky.design.util.handleModeMenuItem
import kotlinx.coroutines.channels.Channel

class ProxyMenu(
    context: Context,
    menuView: View,
    mode: TunnelState.Mode?,
    private val uiStore: UiStore,
    private val requests: Channel<ProxyDesign.Request>,
    private val isAutoGroup: () -> Boolean = { false },
    private val updateConfig: () -> Unit,
) : PopupMenu.OnMenuItemClickListener {
    private val menu = PopupMenu(context, menuView)

    fun show() {
        // 自动组（url-test/fallback/load-balance）才显示恢复自动选择
        menu.menu.findItem(RESET_AUTO_ID)?.isVisible = isAutoGroup()
        menu.show()
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        item.isChecked = !item.isChecked

        if (handleModeMenuItem(item.itemId) { mode ->
                requests.trySend(ProxyDesign.Request.PatchMode(mode))
            }
        ) {
            return true
        }

        when (item.itemId) {
            RESET_AUTO_ID -> {
                requests.trySend(ProxyDesign.Request.ResetAuto)
            }
            R.id.single -> {
                uiStore.proxyLine = 1

                updateConfig()

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.doubles -> {
                uiStore.proxyLine = 2

                updateConfig()

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.multiple -> {
                uiStore.proxyLine = 3

                updateConfig()

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.default_ -> {
                uiStore.proxySort = ProxySort.Default

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.name -> {
                uiStore.proxySort = ProxySort.Title

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            R.id.delay -> {
                uiStore.proxySort = ProxySort.Delay

                requests.trySend(ProxyDesign.Request.ReloadAll)
            }
            else -> return false
        }

        return true
    }

    init {
        menu.menuInflater.inflate(R.menu.menu_proxy, menu.menu)

        menu.menu.apply {
            when (uiStore.proxyLine){
                1 -> findItem(R.id.single).isChecked = true
                2 -> findItem(R.id.doubles).isChecked = true
                3 -> findItem(R.id.multiple).isChecked = true
            }

            when (uiStore.proxySort) {
                ProxySort.Default -> findItem(R.id.default_).isChecked = true
                ProxySort.Title -> findItem(R.id.name).isChecked = true
                ProxySort.Delay -> findItem(R.id.delay).isChecked = true
            }

            checkModeItem(mode)

            add(0, RESET_AUTO_ID, 0, R.string.reset_auto_select)
        }

        menu.setOnMenuItemClickListener(this)
    }

    companion object {
        private const val RESET_AUTO_ID = 0x7f0a0001
    }
}
