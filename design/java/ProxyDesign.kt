package lucky.design

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import androidx.viewpager2.widget.ViewPager2
import lucky.core.model.Proxy
import lucky.core.model.TunnelState
import lucky.design.adapter.ProxyAdapter
import lucky.design.adapter.ProxyPageAdapter
import lucky.design.component.ProxyMenu
import lucky.design.component.ProxyViewConfig
import lucky.design.databinding.DesignProxyBinding
import lucky.design.model.ProxyState
import lucky.design.store.UiStore
import lucky.design.util.applyFrom
import lucky.design.util.layoutInflater
import lucky.design.util.resolveThemedColor
import lucky.design.util.root
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ProxyDesign(
    context: Context,
    overrideMode: TunnelState.Mode?,
    groupNames: List<String>,
    uiStore: UiStore,
    title: String? = null,
) : Design<ProxyDesign.Request>(context) {
    sealed class Request {
        object ReloadAll : Request()

        data class PatchMode(val mode: TunnelState.Mode?) : Request()
        data class Reload(val index: Int) : Request()
        data class Select(val index: Int, val name: String) : Request()
        data class UrlTest(val index: Int) : Request()
        data class NodeMenu(val name: String) : Request()
        object ResetAuto : Request()
    }

    private val binding = DesignProxyBinding
        .inflate(context.layoutInflater, context.root, false)

    private var config = ProxyViewConfig(context, uiStore.proxyLine)

    /** 当前组是否手动选择组（Selector）；自动组菜单里显示「恢复自动选择」。 */
    var selectableGroup: Boolean = true

    private val menu: ProxyMenu by lazy {
        ProxyMenu(context, binding.menuView, overrideMode, uiStore, requests,
            isAutoGroup = { !selectableGroup }) {
            config.proxyLine = uiStore.proxyLine
        }
    }

    private val adapter: ProxyPageAdapter
        get() = binding.pagesView.adapter!! as ProxyPageAdapter

    private var horizontalScrolling = false
    private val verticalBottomScrolled: Boolean
        get() = adapter.states[binding.pagesView.currentItem].bottom
    private var urlTesting: Boolean
        get() = adapter.states[binding.pagesView.currentItem].urlTesting
        set(value) {
            adapter.states[binding.pagesView.currentItem].urlTesting = value
        }

    override val root: View = binding.root

    suspend fun updateGroup(
        position: Int,
        proxies: List<Proxy>,
        selectable: Boolean,
        parent: ProxyState,
        links: Map<String, ProxyState>
    ) {
        selectableGroup = selectable
        adapter.updateAdapter(position, proxies, selectable, parent, links)

        adapter.states[position].urlTesting = false

        updateUrlTestButtonStatus()
    }

    suspend fun requestRedrawVisible() {
        withContext(Dispatchers.Main) {
            adapter.requestRedrawVisible()
        }
    }

    init {
        binding.self = this

        binding.activityBarLayout.applyFrom(context)

        // 第二层节点页标题显示组名，不用 Activity 的“代理”标签
        if (title != null) {
            binding.root.findViewById<android.widget.TextView>(
                R.id.activity_bar_title_view
            )?.text = title
        }

        binding.menuView.setOnClickListener {
            menu.show()
        }

        binding.urlTestFloatView.supportImageTintList = ColorStateList.valueOf(
            context.resolveThemedColor(com.google.android.material.R.attr.colorOnPrimary)
        )

        // 单组（第二层）不留页签栏
        if (groupNames.size <= 1) {
            binding.tabLayoutView.visibility = View.GONE
            binding.elevationView.visibility = View.GONE
        }

        binding.pagesView.apply {
            adapter = ProxyPageAdapter(
                surface,
                config,
                List(groupNames.size) { index ->
                    ProxyAdapter(config, { name ->
                        requests.trySend(Request.Select(index, name))
                    }) { name ->
                        requests.trySend(Request.NodeMenu(name))
                    }
                },
                showTabs = groupNames.size > 1
            ) {
                if (it == currentItem)
                    updateUrlTestButtonStatus()
            }

            registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageScrollStateChanged(state: Int) {
                    horizontalScrolling = state != ViewPager2.SCROLL_STATE_IDLE

                    updateUrlTestButtonStatus()
                }

                override fun onPageSelected(position: Int) {
                    uiStore.proxyLastGroup = groupNames[position]
                }
            })
        }

        TabLayoutMediator(binding.tabLayoutView, binding.pagesView) { tab, index ->
            tab.text = groupNames[index]
        }.attach()

        val initialPosition = groupNames.indexOf(uiStore.proxyLastGroup)

        binding.pagesView.post {
            if (initialPosition > 0)
                binding.pagesView.setCurrentItem(initialPosition, false)
        }
    }

    fun requestUrlTesting() {
        urlTesting = true

        requests.trySend(Request.UrlTest(binding.pagesView.currentItem))

        updateUrlTestButtonStatus()
    }

    private fun updateUrlTestButtonStatus() {
        if (verticalBottomScrolled || horizontalScrolling || urlTesting) {
            binding.urlTestFloatView.hide()
        } else {
            binding.urlTestFloatView.show()
        }

        if (urlTesting) {
            binding.urlTestView.visibility = View.GONE
            binding.urlTestProgressView.visibility = View.VISIBLE
        } else {
            binding.urlTestView.visibility = View.VISIBLE
            binding.urlTestProgressView.visibility = View.GONE
        }
    }
}