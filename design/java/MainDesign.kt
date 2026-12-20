package lucky.design

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Choreographer
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import lucky.core.model.DashboardStats
import lucky.core.model.TunnelState
import lucky.design.databinding.DesignAboutBinding
import lucky.design.databinding.DesignMainBinding
import lucky.design.util.dp
import lucky.design.util.layoutInflater
import lucky.design.util.policyColor
import lucky.design.util.resolveThemedColor
import lucky.design.util.rippleDrawable
import lucky.design.util.root
import lucky.design.util.secondaryTextColor
import lucky.design.util.themedTextColor
import lucky.design.view.DistributionBarView
import lucky.design.view.RingView
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.max

class MainDesign(context: Context) : Design<MainDesign.Request>(context) {
    sealed class Request {
        object ToggleStatus : Request()
        object OpenProxy : Request()
        object OpenProfiles : Request()
        object OpenProviders : Request()
        object OpenLogs : Request()
        object OpenHelp : Request()
        object OpenAbout : Request()
        object OpenNewProfile : Request()
        object OpenNetworkInfo : Request()
        object OpenDnsQuery : Request()
        object OpenRules : Request()
        object OpenKernelStatus : Request()
        object OpenConnectivity : Request()
        object CloseAllConnections : Request()
        object FlushDnsCache : Request()
        object UpdateGeo : Request()
        object OpenStorage : Request()
        object OpenLocalProxy : Request()

        /** mode: all/active/policy/rule/host；filter 为过滤值；rule 时 filterPolicy 可选 */
        data class OpenConnections(
            val mode: String,
            val filter: String,
            val title: String,
            val filterPolicy: String? = null
        ) : Request()
    }

    fun openAllConnections() {
        request(
            Request.OpenConnections(
                "all", "",
                context.getString(R.string.dashboard_total_connections)
            )
        )
    }

    fun openActiveConnections() {
        request(
            Request.OpenConnections(
                "active", "",
                context.getString(R.string.dashboard_active_connections)
            )
        )
    }

    private val binding = DesignMainBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    // 速度曲线历史（最近 60 秒）
    private val uploadHistory = ArrayDeque<Long>()
    private val downloadHistory = ArrayDeque<Long>()

    // 动态列表的签名缓存：名字集合不变时只更新数值，避免每秒重建闪烁
    private var legendSignature: List<String> = emptyList()
    private var ruleSignature: List<Pair<String, String>> = emptyList()
    private var hostSignature: List<String> = emptyList()

    suspend fun setProfileName(name: String?) {
        withContext(Dispatchers.Main) {
            binding.profileName = name
        }
    }

    suspend fun setLuckyRunning(running: Boolean) {
        withContext(Dispatchers.Main) {
            binding.luckyRunning = running
            if (!running) {
                uploadHistory.clear()
                downloadHistory.clear()
                renderDashboard(DashboardStats())
            }
        }
    }

    suspend fun setMode(mode: TunnelState.Mode) {
        withContext(Dispatchers.Main) {
            binding.mode = when (mode) {
                TunnelState.Mode.Direct -> context.getString(R.string.direct_mode)
                TunnelState.Mode.Global -> context.getString(R.string.global_mode)
                TunnelState.Mode.Rule -> context.getString(R.string.rule_mode)
                TunnelState.Mode.Script -> "Script"
                TunnelState.Mode.Unknown -> "Unknown"
            }
        }
    }

    suspend fun setHasProviders(has: Boolean) {
        withContext(Dispatchers.Main) {
            binding.hasProviders = has
        }
    }

    suspend fun setDashboard(stats: DashboardStats) {
        withContext(Dispatchers.Main) {
            uploadHistory.addLast(stats.uploadNow)
            downloadHistory.addLast(stats.downloadNow)
            while (uploadHistory.size > 60) uploadHistory.removeFirst()
            while (downloadHistory.size > 60) downloadHistory.removeFirst()
            renderDashboard(stats)
        }
    }

    private fun renderDashboard(stats: DashboardStats) {
        binding.totalConnections.text = stats.totalConnections.toString()
        binding.activeConnections.text = stats.activeConnections.toString()
        binding.uploadSpeed.text = formatSpeed(stats.uploadNow)
        binding.downloadSpeed.text = formatSpeed(stats.downloadNow)
        binding.uploadTotal.text = formatBytes(stats.uploadTotal)
        binding.downloadTotal.text = formatBytes(stats.downloadTotal)

        val peak = max(uploadHistory.maxOrNull() ?: 0L, downloadHistory.maxOrNull() ?: 0L)
        binding.trafficChart.setData(
            uploadHistory.toList(),
            downloadHistory.toList(),
            if (peak > 0) formatSpeed(peak) else ""
        )

        renderPolicies(stats)
        renderRules(stats)
        renderHosts(stats)
    }

    private fun renderPolicies(stats: DashboardStats) {
        val policies = stats.policies.filter { it.traffic > 0 }
        val total = policies.sumOf { it.traffic }
        binding.policyTotal.text = formatBytes(total)
        binding.policyEmpty.visibility = if (policies.isEmpty()) View.VISIBLE else View.GONE
        binding.policyLegend.visibility = if (policies.isEmpty()) View.GONE else View.VISIBLE

        binding.policyBar.setSegments(
            if (total > 0) policies.map {
                (it.traffic.toFloat() / total.toFloat()) to policyColor(it.name)
            } else emptyList()
        )

        // 图例只显示圆点+名称（流量总量在分布条右下），名称集合不变时不重建
        val signature = policies.map { it.name }
        if (signature == legendSignature) return
        legendSignature = signature

        val legend = binding.policyLegend
        legend.removeAllViews()
        for (policy in policies) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), dp(6), dp(4), dp(6))
                isClickable = true
                isFocusable = true
                background = rippleDrawable(borderless = true)
                layoutParams = ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(14)
                    bottomMargin = dp(4)
                }
                setOnClickListener {
                    request(
                        Request.OpenConnections("policy", policy.name, policy.name)
                    )
                }
            }
            val dot = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(policyColor(policy.name))
                }
            }
            val label = TextView(context).apply {
                text = policy.name
                textSize = 13f
                // 名称完整显示：不设 maxLines/ellipsize，流式布局按全宽测量
                setPadding(dp(6), 0, 0, 0)
                setTextColor(primaryTextColor())
            }
            item.addView(dot)
            item.addView(label)
            legend.addView(item)
        }
    }

    private fun renderRules(stats: DashboardStats) {
        val rules = stats.rules.filter { it.count > 0 }
        binding.ruleEmpty.visibility = if (rules.isEmpty()) View.VISIBLE else View.GONE

        val signature = rules.map { it.name to it.policy }
        val container = binding.ruleContainer
        if (signature != ruleSignature) {
            ruleSignature = signature
            container.removeAllViews()
            for (rule in rules) {
                container.addView(createRuleCard(rule.name, rule.policy))
            }
        }

        val maxCount = rules.maxOfOrNull { it.count } ?: 0L
        rules.forEachIndexed { index, rule ->
            val card = container.getChildAt(index) ?: return@forEachIndexed
            val ring = card.findViewWithTag<RingView>("ring")
            val count = card.findViewWithTag<TextView>("count")
            ring?.fraction = if (maxCount > 0) rule.count.toFloat() / maxCount.toFloat() else 0f
            count?.text = formatCount(rule.count)
        }
    }

    private fun createRuleCard(name: String, policy: String): View {
        val card = MaterialCardView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(120), ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(14)
            }
            radius = dp(20).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            setCardBackgroundColor(surfaceColor())
            setStrokeColor(borderColor())
            isClickable = true
            isFocusable = true
            foreground = rippleDrawable(borderless = false)
            setOnClickListener {
                request(
                    Request.OpenConnections(
                        "rule", name, name, filterPolicy = policy
                    )
                )
            }
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(10), dp(14), dp(10), dp(14))
        }
        val ringBox = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(68), dp(68))
        }
        val ring = RingView(context).apply {
            tag = "ring"
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        val count = TextView(context).apply {
            tag = "count"
            text = "0"
            textSize = 18f
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        ringBox.addView(ring)
        ringBox.addView(count)
        val nameView = TextView(context).apply {
            text = name
            textSize = 13f
            gravity = Gravity.CENTER
            maxLines = 2
            setPadding(0, dp(10), 0, 0)
            setTextColor(primaryTextColor())
        }
        val policyView = TextView(context).apply {
            text = policy
            textSize = 12f
            gravity = Gravity.CENTER
            maxLines = 2
            setTextColor(primaryTextColor())
        }
        column.addView(ringBox)
        column.addView(nameView)
        column.addView(policyView)
        card.addView(column)
        return card
    }

    private fun renderHosts(stats: DashboardStats) {
        val hosts = stats.hosts.filter { it.traffic > 0 }.take(10)
        binding.hostEmpty.visibility = if (hosts.isEmpty()) View.VISIBLE else View.GONE

        val signature = hosts.map { it.name }
        val container = binding.hostContainer
        if (signature != hostSignature) {
            hostSignature = signature
            container.removeAllViews()
            for (host in hosts) {
                container.addView(createHostRow(host.name))
            }
        }

        val maxTraffic = hosts.maxOfOrNull { it.traffic } ?: 0L
        hosts.forEachIndexed { index, host ->
            val row = container.getChildAt(index) ?: return@forEachIndexed
            val bar = row.findViewWithTag<DistributionBarView>("bar")
            val value = row.findViewWithTag<TextView>("value")
            val fraction = if (maxTraffic > 0) host.traffic.toFloat() / maxTraffic.toFloat() else 0f
            bar?.setSegments(listOf(fraction to 0xFF2196F3.toInt()))
            value?.text = formatBytes(host.traffic)
        }
    }

    private fun createHostRow(name: String): View {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(8))
            isClickable = true
            isFocusable = true
            background = rippleDrawable(borderless = false)
            setOnClickListener {
                request(Request.OpenConnections("host", name, name))
            }
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nameView = TextView(context).apply {
            text = name
            textSize = 13f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val value = TextView(context).apply {
            tag = "value"
            text = "0 B"
            textSize = 12f
            setTextColor(secondaryTextColor())
        }
        header.addView(nameView)
        header.addView(value)
        val bar = DistributionBarView(context).apply {
            tag = "bar"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6)
            ).apply { topMargin = dp(8) }
        }
        column.addView(header)
        column.addView(bar)
        return column
    }

    /** 代理模式选择结果，mode 为 null 表示「不修改」（跟随配置）。 */
    data class ModeChoice(val mode: TunnelState.Mode?)

    /** 弹出模式选择（规则/全局/直连/不修改），取消返回 null。 */
    suspend fun showModePicker(current: TunnelState.Mode?): ModeChoice? {
        val modes = listOf(
            TunnelState.Mode.Rule,
            TunnelState.Mode.Global,
            TunnelState.Mode.Direct,
            null
        )
        val labels = arrayOf(
            context.getString(R.string.rule_mode),
            context.getString(R.string.global_mode),
            context.getString(R.string.direct_mode),
            context.getString(R.string.dont_modify)
        )
        return withContext(Dispatchers.Main) {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                AlertDialog.Builder(context)
                    .setTitle(R.string.dashboard_mode_entry)
                    .setSingleChoiceItems(labels, modes.indexOf(current)) { dialog, which ->
                        dialog.dismiss()
                        if (cont.isActive) {
                            cont.resumeWith(Result.success(ModeChoice(modes[which])))
                        }
                    }
                    .setNegativeButton(R.string.cancel) { _, _ ->
                        if (cont.isActive) cont.resumeWith(Result.success(null))
                    }
                    .setOnDismissListener {
                        if (cont.isActive) cont.resumeWith(Result.success(null))
                    }
                    .show()
            }
        }
    }

    suspend fun confirm(title: String, message: String): Boolean {
        return withContext(Dispatchers.Main) {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                AlertDialog.Builder(context)
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton(R.string.ok) { _, _ ->
                        if (cont.isActive) cont.resumeWith(Result.success(true))
                    }
                    .setNegativeButton(R.string.cancel) { _, _ ->
                        if (cont.isActive) cont.resumeWith(Result.success(false))
                    }
                    .setOnDismissListener {
                        if (cont.isActive) cont.resumeWith(Result.success(false))
                    }
                    .show()
            }
        }
    }

    suspend fun showAbout(versionName: String) {
        withContext(Dispatchers.Main) {
            val binding = DesignAboutBinding.inflate(context.layoutInflater).apply {
                this.versionName = versionName
            }

            AlertDialog.Builder(context)
                .setView(binding.root)
                .show()
        }
    }

    init {
        binding.self = this
        binding.selectedTab = 0

        // 自写底栏：四页都是本页 Tab，底栏常驻，不再跳新页面
        binding.bottomNavigationCard.clipToOutline = true
        binding.navAnalysis.setOnClickListener { selectTab(0) }
        binding.navPolicy.setOnClickListener { selectTab(1) }
        binding.navTools.setOnClickListener { selectTab(2) }
        binding.navSettings.setOnClickListener { selectTab(3) }
        listOf(
            binding.navAnalysis to binding.navAnalysisIcon,
            binding.navPolicy to binding.navPolicyIcon,
            binding.navTools to binding.navToolsIcon,
            binding.navSettings to binding.navSettingsIcon
        ).forEach { (cell, icon) ->
            cell.setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        binding.navPill.animate().scaleY(1.3f).setDuration(120).start()
                        cell.animate().scaleX(1.18f).scaleY(1.18f).setDuration(120).start()
                    }
                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        binding.navPill.animate().scaleY(1f).setDuration(220)
                            .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
                        cell.animate().scaleX(1f).scaleY(1f).setDuration(260)
                            .setInterpolator(android.view.animation.OvershootInterpolator(2f)).start()
                    }
                }
                false
            }
        }
        updateBottomNav()
    }

    /** 切 Tab 时通知 MainActivity（如切到策略页刷新策略组）。 */
    var onTabSelected: ((Int) -> Unit)? = null

    val currentTab: Int
        get() = binding.selectedTab

    fun selectTab(tab: Int) {
        binding.selectedTab = tab
        updateBottomNav()
        // 切页立即刷新玻璃背景，不带上一页的颜色：
        // 先把绑定/布局刷完，等新页画出来再采样，避免采到上一页
        lastScrollSignature = Int.MIN_VALUE
        lastBackdropAt = 0
        binding.executePendingBindings()
        root.postOnAnimation { captureBackdrop() }
        onTabSelected?.invoke(tab)
    }

    /** 把策略/设置两页的根 View 嵌入底栏上方的 Tab 容器。 */
    fun attachTabContent(policyRoot: View, settingsRoot: View) {
        binding.policyTabContainer.addView(
            policyRoot,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        binding.settingsTabContainer.addView(
            settingsRoot,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun updateBottomNav() {
        val purple = context.resolveThemedColor(com.google.android.material.R.attr.colorSecondary)
        val gray = 0xFF8E8E93.toInt()
        fun style(cell: View, icon: ImageView, text: TextView, selected: Boolean) {
            val color = if (selected) purple else gray
            icon.imageTintList = ColorStateList.valueOf(color)
            text.setTextColor(color)
            text.setShadowLayer(3f, 0f, 1f, 0x26000000)
            cell.background = null
        }
        val tab = binding.selectedTab
        style(binding.navAnalysis, binding.navAnalysisIcon, binding.navAnalysisText, tab == 0)
        style(binding.navPolicy, binding.navPolicyIcon, binding.navPolicyText, tab == 1)
        style(binding.navTools, binding.navToolsIcon, binding.navToolsText, tab == 2)
        style(binding.navSettings, binding.navSettingsIcon, binding.navSettingsText, tab == 3)
        moveNavPill(tab)
    }

    private var pillPlaced = false

    // 选中胶囊滑到目标格：滑动中横向拉伸，像液态玻璃水滴，不要高光
    private fun moveNavPill(tab: Int) {
        val cell = listOf(
            binding.navAnalysis, binding.navPolicy, binding.navTools, binding.navSettings
        )[tab]
        val pill = binding.navPill
        pill.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        if (pill.background == null) {
            pill.background = GradientDrawable().apply {
                setColor(0x408E8E93)
                cornerRadius = dp(19).toFloat()
            }
        }
        cell.post {
            if (cell.width == 0) return@post
            val params = pill.layoutParams
            if (params.width != cell.width) {
                params.width = cell.width
                pill.layoutParams = params
            }
            val targetX = cell.left.toFloat()
            if (!pillPlaced) {
                pill.translationX = targetX
                pillPlaced = true
            } else if (pill.translationX != targetX) {
                pill.animate().cancel()
                pill.scaleX = 1.3f
                pill.animate()
                    .translationX(targetX)
                    .scaleX(1f)
                    .setDuration(340)
                    .setInterpolator(android.view.animation.OvershootInterpolator(0.8f))
                    .start()
            }
        }
    }

    // 底栏玻璃背景：定期把栏后内容缩小采样塞进模糊层，透出下面内容的颜色
    private var backdropBitmap: Bitmap? = null
    private var backdropAttached = false
    private var lastBackdropAt = 0L
    private var lastScrollSignature = Int.MIN_VALUE
    private var scrollViews: List<View>? = null

    private fun scrollSignature(): Int {
        val views = scrollViews ?: mutableListOf<View>().also { found ->
            fun walk(view: View) {
                if (view is android.widget.ScrollView ||
                    view is androidx.core.widget.NestedScrollView
                ) found.add(view)
                if (view is ViewGroup) {
                    for (i in 0 until view.childCount) walk(view.getChildAt(i))
                }
            }
            walk(root)
            scrollViews = found
        }
        return views.sumOf { it.scrollY }
    }
    private val backdropFrame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (root.isAttachedToWindow) {
                backdropAttached = true
                val now = frameTimeNanos / 1_000_000
                if (root.isShown && root.hasWindowFocus()) {
                    // 滑动中每帧跟随，静止时每秒刷新一次（仪表盘数值变化）
                    val signature = scrollSignature()
                    if (signature != lastScrollSignature || now - lastBackdropAt >= 1000) {
                        lastScrollSignature = signature
                        lastBackdropAt = now
                        captureBackdrop()
                    }
                }
            } else if (backdropAttached) {
                return
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        Choreographer.getInstance().postFrameCallback(backdropFrame)
    }

    private fun captureBackdrop() {
        val nav = binding.bottomNavigationCard
        if (nav.width == 0 || nav.height == 0) return
        try {
            val scale = 10
            val width = (nav.width / scale).coerceAtLeast(1)
            val height = (nav.height / scale).coerceAtLeast(1)
            val bitmap = backdropBitmap?.takeIf {
                it.width == width && it.height == height && !it.isRecycled
            } ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val navLoc = IntArray(2)
            val rootLoc = IntArray(2)
            nav.getLocationOnScreen(navLoc)
            root.getLocationOnScreen(rootLoc)
            bitmap.eraseColor(0)
            val canvas = Canvas(bitmap)
            canvas.scale(1f / scale, 1f / scale)
            canvas.translate(
                -(navLoc[0] - rootLoc[0]).toFloat(),
                -(navLoc[1] - rootLoc[1]).toFloat()
            )
            // 只画底栏那一条区域，省掉整页绘制，滑动不卡
            canvas.clipRect(
                (navLoc[0] - rootLoc[0]).toFloat(),
                (navLoc[1] - rootLoc[1]).toFloat(),
                (navLoc[0] - rootLoc[0] + nav.width).toFloat(),
                (navLoc[1] - rootLoc[1] + nav.height).toFloat()
            )
            nav.visibility = View.INVISIBLE
            try {
                root.draw(canvas)
            } finally {
                nav.visibility = View.VISIBLE
            }
            if (backdropBitmap !== bitmap) {
                backdropBitmap?.recycle()
                backdropBitmap = bitmap
                binding.glassBackdrop.setImageBitmap(bitmap)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    binding.glassBackdrop.setRenderEffect(
                        RenderEffect.createBlurEffect(28f, 28f, Shader.TileMode.CLAMP)
                    )
                }
            } else {
                binding.glassBackdrop.invalidate()
            }
            binding.glassBackdrop.visibility = View.VISIBLE
        } catch (e: Exception) {
            // 采样失败就只用染色层，不影响使用
            binding.glassBackdrop.visibility = View.GONE
        }
    }

    fun request(request: Request) {
        requests.trySend(request)
    }

    private fun surfaceColor(): Int =
        context.resolveThemedColor(R.attr.colorGlassCard)

    private fun borderColor(): Int = context.resolveThemedColor(R.attr.colorGlassBorder)

    private fun primaryTextColor(): Int =
        themedTextColor(android.R.attr.textColorPrimary)

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024) return trimDecimal(kb, 1) + " KB"
            val mb = kb / 1024.0
            if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            if (gb < 1024) return String.format(Locale.US, "%.2f GB", gb)
            return String.format(Locale.US, "%.2f TB", gb / 1024.0)
        }

        fun formatSpeed(bytesPerSecond: Long): String {
            val kb = bytesPerSecond / 1024.0
            if (kb < 1024) return trimDecimal(kb, 2) + " KB/s"
            val mb = kb / 1024.0
            if (mb < 1024) return trimDecimal(mb, 2) + " MB/s"
            return trimDecimal(mb / 1024.0, 2) + " GB/s"
        }

        /** 命中数：>=10000 显示中文缩写，如 1万、1.2万 */
        fun formatCount(count: Long): String {
            if (count < 10000) return count.toString()
            if (count < 100000000) return trimDecimal(count / 10000.0, 1) + "万"
            return trimDecimal(count / 100000000.0, 1) + "亿"
        }

        private fun trimDecimal(value: Double, decimals: Int): String {
            if (value == 0.0) return "0"
            return String.format(Locale.US, "%.${decimals}f", value)
                .trimEnd('0').trimEnd('.')
        }
    }
}
