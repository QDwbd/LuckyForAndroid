package lucky.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lucky.core.model.Proxy
import lucky.core.model.TunnelState
import lucky.design.databinding.DesignPolicyGroupsBinding
import lucky.design.util.applyFrom
import lucky.design.util.checkModeItem
import lucky.design.util.dp
import lucky.design.util.handleModeMenuItem
import lucky.design.util.layoutInflater
import lucky.design.util.policyColor
import lucky.design.util.resolveThemedColor
import lucky.design.util.rippleDrawable
import lucky.design.util.root
import lucky.design.util.secondaryTextColor
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * 策略第一层：策略组卡片列表（Egern 式）。
 * 点卡片发 OpenGroup，由 PolicyActivity 打开第二层节点页。
 * 顶部菜单只有模式切换（与 ProxyMenu 的 PatchMode 逻辑一致）。
 */
class PolicyGroupsDesign(
    context: Context,
    overrideMode: TunnelState.Mode?,
    private val embedded: Boolean = false,
) : Design<PolicyGroupsDesign.Request>(context) {

    sealed class Request {
        data class OpenGroup(val name: String) : Request()
        object OpenProfiles : Request()
        data class PatchMode(val mode: TunnelState.Mode?) : Request()
    }

    data class Item(
        val name: String,
        val type: Proxy.Type,
        val now: String,
        val icon: String,
    )

    private val binding = DesignPolicyGroupsBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    private val menu = PopupMenu(context, binding.menuView)

    suspend fun setGroups(items: List<Item>) {
        withContext(Dispatchers.Main) {
            binding.policyEmpty.visibility = View.GONE
            binding.policyScroll.visibility = View.VISIBLE

            val scrollY = binding.policyScroll.scrollY
            val container = binding.policyContainer
            container.removeAllViews()
            items.forEach { container.addView(createCard(it)) }
            // 从第二层返回刷新时保持滚动位置
            binding.policyScroll.post { binding.policyScroll.scrollTo(0, scrollY) }
        }
    }

    /** 空状态：直连提示 / 服务未运行 / 无策略组。showImport 时显示“去导入配置”按钮。 */
    suspend fun setEmpty(text: String, showImport: Boolean) {
        withContext(Dispatchers.Main) {
            binding.policyContainer.removeAllViews()
            binding.policyScroll.visibility = View.GONE
            binding.policyEmpty.visibility = View.VISIBLE
            binding.policyEmptyText.text = text
            binding.policyImportButton.visibility =
                if (showImport) View.VISIBLE else View.GONE
        }
    }

    suspend fun setOverrideMode(mode: TunnelState.Mode?) {
        withContext(Dispatchers.Main) {
            menu.menu.checkModeItem(mode)
        }
    }

    private fun typeText(type: Proxy.Type): String = when (type) {
        Proxy.Type.Selector -> context.getString(R.string.policy_type_selector)
        Proxy.Type.URLTest -> context.getString(R.string.policy_type_urltest)
        Proxy.Type.Fallback -> context.getString(R.string.policy_type_fallback)
        Proxy.Type.LoadBalance -> context.getString(R.string.policy_type_loadbalance)
        Proxy.Type.Relay -> context.getString(R.string.policy_type_relay)
        else -> type.name
    }

    private fun createCard(item: Item): View {
        val card = MaterialCardView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
            radius = dp(22).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            setCardBackgroundColor(
                context.resolveThemedColor(R.attr.colorGlassCard)
            )
            setStrokeColor(context.resolveThemedColor(R.attr.colorGlassBorder))
            isClickable = true
            isFocusable = true
            foreground = rippleDrawable()
            setOnClickListener {
                requests.trySend(Request.OpenGroup(item.name))
            }
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        row.addView(createIcon(item))

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginStart = dp(14) }
        }
        column.addView(TextView(context).apply {
            text = item.name
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        column.addView(TextView(context).apply {
            val subtitle = if (item.now.isEmpty()) {
                typeText(item.type)
            } else {
                "${typeText(item.type)} · ${item.now}"
            }
            text = subtitle
            textSize = 13f
            setTextColor(secondaryTextColor())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(column)

        row.addView(TextView(context).apply {
            text = "›"
            textSize = 18f
            setTextColor(secondaryTextColor())
            setPadding(dp(8), 0, 0, 0)
        })

        card.addView(row)
        return card
    }

    /** 左侧图标：有 icon URL 加载图片，失败/无图标用组名首字母彩色圆角块占位。 */
    private fun createIcon(item: Item): View {
        val size = dp(44)
        val frame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
        }

        val placeholder = TextView(context).apply {
            text = item.name.trim().firstOrNull()
                ?.toString()?.uppercase(Locale.ROOT) ?: "?"
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(policyColor(item.name))
            }
            layoutParams = FrameLayout.LayoutParams(size, size)
        }
        frame.addView(placeholder)

        val url = item.icon.trim()
        if (url.startsWith("http://") || url.startsWith("https://")) {
            val image = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(size, size)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(
                        context.resolveThemedColor(
                            R.attr.colorGlassCard
                        )
                    )
                }
                clipToOutline = true
                visibility = View.GONE
                tag = url
            }
            frame.addView(image)
            loadIcon(url, image, placeholder)
        }

        return frame
    }

    private fun loadIcon(url: String, image: ImageView, placeholder: View) {
        IconCache.get(url)?.also {
            image.setImageBitmap(it)
            image.visibility = View.VISIBLE
            placeholder.visibility = View.GONE
            return
        }
        if (IconCache.isFailed(url))
            return

        launch(Dispatchers.IO) {
            val bitmap = runCatching { downloadBitmap(url) }.getOrNull()
            if (bitmap == null) {
                IconCache.markFailed(url)
                return@launch
            }
            IconCache.put(url, bitmap)
            withContext(Dispatchers.Main) {
                // 列表已刷新重建时旧 view 不再挂载，tag 对不上就丢弃
                if (image.tag == url) {
                    image.setImageBitmap(bitmap)
                    image.visibility = View.VISIBLE
                    placeholder.visibility = View.GONE
                }
            }
        }
    }

    private fun downloadBitmap(url: String): Bitmap? {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = true
            if (connection.responseCode !in 200..299)
                return null

            val bytes = connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > MAX_ICON_BYTES)
                        return null
                }
                out.toByteArray()
            }

            // 先量尺寸再采样解码，避免大图吃内存；SVG 等解不出返回 null 走占位
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0)
                return null

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 128 &&
                bounds.outHeight / (sample * 2) >= 128
            ) {
                sample *= 2
            }
            return BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun onMenuItemClick(item: MenuItem): Boolean {
        return handleModeMenuItem(item.itemId) { mode ->
            requests.trySend(Request.PatchMode(mode))
        }
    }

    init {
        binding.self = this
        binding.embedded = embedded
        binding.activityBarLayout.applyFrom(context)
        // 大标题在下方单独显示，顶栏不重复
        binding.root.findViewById<TextView>(R.id.activity_bar_title_view)?.text = ""

        menu.menuInflater.inflate(R.menu.menu_policy, menu.menu)
        menu.setOnMenuItemClickListener { onMenuItemClick(it) }
        binding.menuView.setOnClickListener { menu.show() }

        // 初始勾选（不走 suspend 版，init 时直接设）
        menu.menu.checkModeItem(overrideMode)

        binding.policyImportButton.setOnClickListener {
            requests.trySend(Request.OpenProfiles)
        }
    }

    private object IconCache {
        private val cache = LruCache<String, Bitmap>(64)
        private val failed = mutableSetOf<String>()

        @Synchronized
        fun get(url: String): Bitmap? = cache.get(url)

        @Synchronized
        fun put(url: String, bitmap: Bitmap) {
            cache.put(url, bitmap)
        }

        @Synchronized
        fun isFailed(url: String): Boolean = url in failed

        @Synchronized
        fun markFailed(url: String) {
            failed.add(url)
        }
    }

    companion object {
        private const val MAX_ICON_BYTES = 2 * 1024 * 1024
    }
}
