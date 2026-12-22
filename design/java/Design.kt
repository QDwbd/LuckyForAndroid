package lucky.design

import android.content.Context
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import lucky.design.ui.Surface
import lucky.design.ui.ToastDuration
import lucky.design.util.setOnInsertsChangedListener
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

abstract class Design<R>(val context: Context) :
    CoroutineScope by CoroutineScope(Dispatchers.Unconfined) {
    abstract val root: View

    val surface = Surface()
    val requests: Channel<R> = Channel(Channel.UNLIMITED)

    suspend fun showToast(
        resId: Int,
        duration: ToastDuration,
        configure: Snackbar.() -> Unit = {}
    ) {
        return showToast(context.getString(resId), duration, configure)
    }

    suspend fun showToast(
        message: CharSequence,
        duration: ToastDuration,
        configure: Snackbar.() -> Unit = {}
    ) {
        withContext(Dispatchers.Main) {
            Snackbar.make(
                root,
                message,
                when (duration) {
                    ToastDuration.Short -> Snackbar.LENGTH_SHORT
                    ToastDuration.Long -> Snackbar.LENGTH_LONG
                    ToastDuration.Indefinite -> Snackbar.LENGTH_INDEFINITE
                }
            ).apply(configure).show()
        }
    }

    init {
        when (context) {
            is AppCompatActivity -> registerInsets(context, surface)
        }
    }

    companion object {

        private val surfaces =
            java.util.WeakHashMap<AppCompatActivity, MutableList<java.lang.ref.WeakReference<Surface>>>()

        @Synchronized
        private fun registerInsets(activity: AppCompatActivity, surface: Surface) {
            val list = surfaces.getOrPut(activity) {
                activity.window.decorView.setOnInsertsChangedListener { insets ->
                    synchronized(Design::class.java) {
                        surfaces[activity]?.let { refs ->
                            refs.removeAll { it.get() == null }
                            refs.forEach { ref ->
                                ref.get()?.let {
                                    if (it.insets != insets) it.insets = insets
                                }
                            }
                        }
                    }
                }
                mutableListOf()
            }
            list.add(java.lang.ref.WeakReference(surface))
            list.firstNotNullOfOrNull { it.get()?.insets }?.let { current ->
                if (surface.insets != current) surface.insets = current
            }
            activity.window.decorView.requestApplyInsets()
        }
    }
}
