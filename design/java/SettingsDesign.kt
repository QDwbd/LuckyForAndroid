package lucky.design

import android.content.Context
import android.view.View
import lucky.design.databinding.DesignSettingsBinding
import lucky.design.util.applyFrom
import lucky.design.util.bindAppBarElevation
import lucky.design.util.layoutInflater
import lucky.design.util.root

class SettingsDesign(
    context: Context,
    private val embedded: Boolean = false,
) : Design<SettingsDesign.Request>(context) {
    enum class Request {
        StartApp, StartNetwork, StartOverride, StartKernelFeature,
    }

    private val binding = DesignSettingsBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    init {
        binding.self = this
        binding.embedded = embedded

        binding.activityBarLayout.applyFrom(context)

        binding.scrollRoot.bindAppBarElevation(binding.activityBarLayout)
    }

    fun request(request: Request) {
        requests.trySend(request)
    }
}