package lucky

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContract
import androidx.appcompat.app.AppCompatActivity
import lucky.common.compat.isAllowForceDarkCompat
import lucky.common.compat.isLightNavigationBarCompat
import lucky.common.compat.isLightStatusBarsCompat
import lucky.common.compat.isSystemBarsTranslucentCompat
import lucky.core.bridge.LuckyException
import lucky.design.Design
import lucky.design.model.DarkMode
import lucky.design.store.UiStore
import lucky.design.ui.DayNight
import lucky.design.util.BackgroundImage
import lucky.design.util.applyThemeColorOverlay
import lucky.design.util.resolveThemedBoolean
import lucky.design.util.resolveThemedColor
import lucky.design.util.showExceptionToast
import lucky.remote.Broadcasts
import lucky.remote.Remote
import lucky.util.ActivityResultLifecycle
import lucky.util.ApplicationObserver
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.util.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.suspendCancellableCoroutine
import lucky.design.R

abstract class BaseActivity<D : Design<*>> : AppCompatActivity(),
    CoroutineScope by MainScope(),
    Broadcasts.Observer {

    protected val uiStore by lazy { UiStore(this) }
    protected val events = Channel<Event>(Channel.UNLIMITED)
    protected var activityStarted: Boolean = false
    protected val luckyRunning: Boolean
        get() = Remote.broadcasts.luckyRunning
    protected var design: D? = null
        set(value) {
            field = value
            if (value != null) {
                setContentView(wrapWithBackground(value.root))
            } else {
                backgroundView = null
                setContentView(View(this))
            }
        }

    private var backgroundView: ImageView? = null

    private fun wrapWithBackground(root: View): View {
        (root.parent as? ViewGroup)?.removeView(root)

        val bitmap = BackgroundImage.load(this)
        if (bitmap == null) {
            backgroundView = null
            return root
        }

        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageBitmap(bitmap)
            alpha = backgroundAlpha()
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        backgroundView = image

        return FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            addView(image)
            addView(
                root,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
    }

    private fun backgroundAlpha(): Float =
        1f - uiStore.backgroundTransparency.coerceIn(0, 100) / 100f

    fun updateBackgroundAlpha() {
        backgroundView?.alpha = backgroundAlpha()
    }

    private var defer: suspend () -> Unit = {}
    private var deferRunning = false
    private val nextRequestKey = AtomicInteger(0)
    private var dayNight: DayNight = DayNight.Day

    protected abstract suspend fun main()

    fun defer(operation: suspend () -> Unit) {
        this.defer = operation
    }

    suspend fun <I, O> startActivityForResult(
        contracts: ActivityResultContract<I, O>,
        input: I,
    ): O = withContext(Dispatchers.Main) {
        val requestKey = nextRequestKey.getAndIncrement().toString()

        ActivityResultLifecycle().use { lifecycle, start ->
            suspendCancellableCoroutine { c ->
                val launcher = activityResultRegistry.register(requestKey, lifecycle, contracts) {
                    if (c.isActive)
                        c.resume(it)
                }

                c.invokeOnCancellation {
                    launcher.unregister()
                }
                start()
                launcher.launch(input)
            }
        }
    }

    suspend fun setContentDesign(design: D) {
        suspendCoroutine<Unit> {
            window.decorView.post {
                this.design = design
                it.resume(Unit)
            }
        }
    }

    override fun attachBaseContext(newBase: Context) {

        val factor = UiStore(newBase).fontSize.factor
        if (factor == 1.0f) {
            super.attachBaseContext(newBase)
            return
        }
        val config = Configuration(newBase.resources.configuration)
        config.fontScale = config.fontScale * factor
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyDayNight()

        launch {
            main()
        }
    }

    override fun onResume() {
        super.onResume()

        val current = design
        if (current != null && BackgroundImage.exists(this) != (backgroundView != null)) {
            design = current
        } else {
            updateBackgroundAlpha()
        }
    }

    override fun onStart() {
        super.onStart()
        activityStarted = true
        Remote.broadcasts.addObserver(this)
        events.trySend(Event.ActivityStart)
    }

    override fun onStop() {
        super.onStop()
        activityStarted = false
        Remote.broadcasts.removeObserver(this)
        events.trySend(Event.ActivityStop)
    }

    override fun onDestroy() {
        design?.cancel()
        cancel()
        super.onDestroy()
    }

    override fun finish() {
        if (deferRunning) return
        deferRunning = true

        launch {
            try {
                defer()
            } finally {
                withContext(NonCancellable) {
                    super.finish()
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        if (queryDayNight(newConfig) != dayNight) {
            ApplicationObserver.createdActivities.forEach {
                it.recreate()
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        this.onBackPressed()
        return true
    }

    override fun onProfileChanged() {
        events.trySend(Event.ProfileChanged)
    }

    override fun onProfileUpdateCompleted(uuid: UUID?) {
    }

    override fun onProfileUpdateFailed(uuid: UUID?, reason: String?) {
    }

    override fun onProfileLoaded() {
        events.trySend(Event.ProfileLoaded)
    }

    override fun onServiceRecreated() {
        events.trySend(Event.ServiceRecreated)
    }

    override fun onStarted() {
        events.trySend(Event.LuckyStart)
    }

    override fun onStopped(cause: String?) {
        events.trySend(Event.LuckyStop)

        if (cause != null && activityStarted) {
            launch {
                design?.showExceptionToast(LuckyException(cause))
            }
        }
    }

    private fun queryDayNight(config: Configuration = resources.configuration): DayNight {
        return when (uiStore.darkMode) {
            DarkMode.Auto -> if (config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) DayNight.Night else DayNight.Day
            DarkMode.ForceLight -> DayNight.Day
            DarkMode.ForceDark -> DayNight.Night
        }
    }

    private fun applyDayNight(config: Configuration = resources.configuration) {
        val dayNight = queryDayNight(config)
        when (dayNight) {
            DayNight.Night -> theme.applyStyle(R.style.AppThemeDark, true)
            DayNight.Day -> theme.applyStyle(R.style.AppThemeLight, true)
        }

        window.isAllowForceDarkCompat = false
        window.isSystemBarsTranslucentCompat = true

        // Fully transparent status bar so the background image shows through;
        // pre-23 keeps the themed scrim (light status icons unsupported there).
        window.statusBarColor = if (Build.VERSION.SDK_INT >= 23) {
            android.graphics.Color.TRANSPARENT
        } else {
            resolveThemedColor(android.R.attr.statusBarColor)
        }
        window.navigationBarColor = resolveThemedColor(android.R.attr.navigationBarColor)

        if (Build.VERSION.SDK_INT >= 23) {
            window.isLightStatusBarsCompat = resolveThemedBoolean(android.R.attr.windowLightStatusBar)
        }

        if (Build.VERSION.SDK_INT >= 27) {
            window.isLightNavigationBarCompat = resolveThemedBoolean(android.R.attr.windowLightNavigationBar)
        }

        applyThemeColorOverlay(dayNight == DayNight.Night)

        this.dayNight = dayNight
    }

    enum class Event {
        ServiceRecreated,
        ActivityStart,
        ActivityStop,
        LuckyStop,
        LuckyStart,
        ProfileLoaded,
        ProfileChanged,
    }
}
