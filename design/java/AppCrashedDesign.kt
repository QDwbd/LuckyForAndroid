package lucky.design

import android.content.Context
import android.view.View
import lucky.design.databinding.DesignAppCrashedBinding
import lucky.design.util.applyFrom
import lucky.design.util.bindAppBarElevation
import lucky.design.util.layoutInflater
import lucky.design.util.root

class AppCrashedDesign(context: Context) : Design<Unit>(context) {
    private val binding = DesignAppCrashedBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    fun setAppLogs(logs: String) {
        binding.logsView.text = logs
    }

    init {
        binding.self = this

        binding.activityBarLayout.applyFrom(context)

        binding.scrollRoot.bindAppBarElevation(binding.activityBarLayout)
    }
}