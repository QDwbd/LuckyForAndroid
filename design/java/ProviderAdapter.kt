package lucky.design.adapter

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import lucky.core.model.Provider
import lucky.design.databinding.AdapterProviderBinding
import lucky.design.model.ProviderState
import lucky.design.ui.ObservableCurrentTime
import lucky.design.util.layoutInflater

class ProviderAdapter(
    private val context: Context,
    providers: List<Provider>,
    private val requestUpdate: (Int, Provider) -> Unit,
) : RecyclerView.Adapter<ProviderAdapter.Holder>() {
    class Holder(val binding: AdapterProviderBinding) : RecyclerView.ViewHolder(binding.root)

    private val currentTime = ObservableCurrentTime()

    val states = providers.map { ProviderState(it, it.updatedAt, false) }

    fun updateElapsed() {
        currentTime.update()
    }

    fun notifyUpdated(index: Int) {
        states[index].apply {
            updating = false
        }

        notifyItemChanged(index)
    }

    fun notifyChanged(index: Int) {
        states[index].apply {
            updating = false
            updatedAt = System.currentTimeMillis()
        }

        notifyItemChanged(index)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        return Holder(
            AdapterProviderBinding
                .inflate(context.layoutInflater, parent, false)
                .also { it.currentTime = currentTime }
        )
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val state = states[position]

        holder.binding.provider = state.provider
        holder.binding.state = state
        holder.binding.detail = detailOf(state.provider)
        if (state.provider.vehicleType == Provider.VehicleType.Inline) {
            holder.binding.endView.visibility = View.GONE
            holder.binding.elapsedView.visibility = View.GONE
            holder.binding.divider.visibility = View.GONE
        } else {
            holder.binding.endView.visibility = View.VISIBLE
            holder.binding.elapsedView.visibility = View.VISIBLE
            holder.binding.divider.visibility = View.VISIBLE
            holder.binding.update = View.OnClickListener {
                if (state.updating)
                    return@OnClickListener
                state.updating = true
                notifyItemChanged(position)
                requestUpdate(position, state.provider)
            }
        }
    }

    private fun detailOf(provider: Provider): String {
        fun bytes(v: Long): String = when {
            v >= 1L shl 30 -> "%.1f GB".format(v.toDouble() / (1L shl 30))
            v >= 1L shl 20 -> "%.1f MB".format(v.toDouble() / (1L shl 20))
            v >= 1L shl 10 -> "%.1f KB".format(v.toDouble() / (1L shl 10))
            else -> "$v B"
        }
        val parts = mutableListOf<String>()
        if (provider.type == Provider.Type.Rule) {
            if (provider.ruleCount > 0) parts.add("${provider.ruleCount} 条规则")
            if (provider.behavior.isNotEmpty()) parts.add(provider.behavior)
        } else {
            if (provider.proxyCount > 0) parts.add("${provider.proxyCount} 个节点")
            if (provider.total > 0) {
                parts.add(
                    "已用 ${bytes(provider.upload + provider.download)} / ${bytes(provider.total)}"
                )
            }
            if (provider.expire > 0) {
                val date = java.text.SimpleDateFormat(
                    "yyyy-MM-dd", java.util.Locale.getDefault()
                ).format(java.util.Date(provider.expire * 1000))
                parts.add("到期 $date")
            }
        }
        return parts.joinToString(" · ")
    }

    override fun getItemCount(): Int {
        return states.size
    }
}