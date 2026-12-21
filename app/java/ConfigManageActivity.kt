package lucky

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import lucky.common.log.Log
import lucky.design.NodeManageDesign
import lucky.design.R
import lucky.design.ui.ToastDuration
import lucky.design.util.showExceptionToast
import lucky.service.model.Profile
import lucky.util.withProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 工具页配置段管理（EXTRA_MODE）：
 * group=策略组编辑，provider=proxy/rule providers 增删改。
 * 编辑仿节点管理：全字段表单、必填提示、选填留空不写入、改名同步引用，
 * 保存走 pending+commit 内核校验。
 */
class ConfigManageActivity : BaseActivity<NodeManageDesign>() {
    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_GROUP = "group"
        const val MODE_PROVIDER = "provider"
    }

    private var profile: Profile? = null
    private var yaml: String = ""
    private var entries: List<ConfigYaml.Entry> = emptyList()
    private var saving = false
    private val mode: String get() = intent.getStringExtra(EXTRA_MODE) ?: MODE_GROUP

    override suspend fun main() {
        val title = when (mode) {
            MODE_PROVIDER -> "Provider 管理"
            else -> "策略组管理"
        }
        val design = NodeManageDesign(this, title)
        setContentDesign(design)
        design.onNodeClick = { index -> entries.getOrNull(index)?.let { onEntry(it) } }
        design.onAddClick = { onAdd() }
        reload(design)
    }

    private suspend fun reload(design: NodeManageDesign) {
        val active = withProfile { queryActive() }
        profile = active
        if (active == null || !active.imported) {
            design.showMessage("还没有选中的配置，先去首页选择配置。")
            design.showNodes(emptyList())
            return
        }
        yaml = withContext(Dispatchers.IO) {
            File(filesDir, "imported/${active.uuid}/config.yaml")
                .takeIf { it.exists() }?.readText().orEmpty()
        }
        entries = when (mode) {
            MODE_PROVIDER ->
                ConfigYaml.parseMap(yaml, "proxy-providers:") +
                    ConfigYaml.parseMap(yaml, "rule-providers:")
            else -> ConfigYaml.parseList(yaml, "proxy-groups:")
        }
        val editable = active.type == Profile.Type.File
        design.showMessage(
            when {
                entries.isEmpty() ->
                    "当前配置「${active.name}」还没有${if (mode == MODE_PROVIDER) " provider" else "策略组"}，点下方按钮新增。"
                active.type != Profile.Type.File ->
                    "当前配置「${active.name}」共 ${entries.size} 项。这是订阅配置，更新会覆盖手动修改，不能直接改；克隆为文件配置后可编辑。"
                else ->
                    "当前配置「${active.name}」共 ${entries.size} 项，点条目编辑或删除。"
            }
        )
        design.showNodes(entries.map { entry ->
            NodeManageDesign.Item(
                entry.name.ifEmpty { "(未命名)" },
                subtitleOf(entry)
            )
        })
        if (editable) {
            design.showAddButton(
                if (mode == MODE_PROVIDER) "新增 Provider" else "新增策略组"
            )
        }
    }

    private fun subtitleOf(entry: ConfigYaml.Entry): String {
        val v = entry.values
        val parts = mutableListOf<String>()
        parts.add(
            when (entry.section) {
                "proxy-providers:" -> "节点订阅"
                "rule-providers:" -> "规则集"
                else -> ""
            }
        )
        if (entry.type.isNotEmpty()) parts.add(entry.type)
        listOf("listen", "port", "url", "path", "behavior", "proxy", "rule")
            .firstOrNull { !v[it].isNullOrEmpty() }
            ?.let { parts.add(v[it]!!.lines().first()) }
        return parts.filter { it.isNotEmpty() }.joinToString(" · ")
    }

    private fun onEntry(entry: ConfigYaml.Entry) {
        val design = design ?: return
        if (saving) return
        if (profile?.type != Profile.Type.File) {
            toast(design, "订阅配置不能直接改，先克隆为文件配置")
            return
        }
        AlertDialog.Builder(this)
            .setTitle(entry.name)
            .setItems(arrayOf("编辑", "删除")) { _, which ->
                when (which) {
                    0 -> editEntry(design, entry, isNew = false)
                    1 -> deleteEntry(design, entry)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onAdd() {
        val design = design ?: return
        if (saving || profile?.type != Profile.Type.File) return
        if (mode == MODE_PROVIDER) {
            AlertDialog.Builder(this)
                .setTitle("新增 Provider")
                .setItems(arrayOf("节点订阅 (proxy-providers)", "规则集 (rule-providers)")) { _, which ->
                    val section = if (which == 0) "proxy-providers:" else "rule-providers:"
                    editEntry(
                        design,
                        ConfigYaml.Entry(section, "", "", -1, -1, emptyMap()),
                        isNew = true
                    )
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        } else {
            editEntry(
                design,
                ConfigYaml.Entry("proxy-groups:", "", "", -1, -1, emptyMap()),
                isNew = true
            )
        }
    }

    private fun fieldsOf(entry: ConfigYaml.Entry): List<String> {
        val known = when (entry.section) {
            "proxy-groups:" -> listOf(
                "name", "type", "proxies", "use", "url", "interval", "tolerance",
                "lazy", "expected-status", "filter", "exclude-filter",
                "exclude-type", "include-all", "include-all-proxies",
                "include-all-providers", "hidden", "icon", "default-selected",
                "disable-udp", "empty-fallback", "max-failed-times", "strategy"
            )
            "proxy-providers:" -> listOf(
                "name", "type", "url", "path", "interval", "filter",
                "exclude-filter", "exclude-type", "health-check", "override",
                "header", "proxy"
            )
            else -> listOf(
                "name", "type", "behavior", "format", "url", "path",
                "interval", "proxy", "payload"
            )
        }
        return known + entry.values.keys.filter { it !in known }
    }

    private fun requiredOf(entry: ConfigYaml.Entry, values: Map<String, String>): List<String> {
        fun filled(key: String) = !values[key].isNullOrBlank()
        val missing = mutableListOf<String>()
        if (!filled("name")) missing.add("name")
        if (!filled("type")) missing.add("type")
        when (values["type"]?.trim()?.lowercase()) {
            "http" -> if (!filled("url")) missing.add("url（http 类型必填）")
            "file" -> if (!filled("path")) missing.add("path（file 类型必填）")
            "inline" -> if (!filled("payload")) missing.add("payload（inline 类型必填）")
            "url-test", "fallback", "load-balance" ->
                if (!filled("url")) missing.add("url（自动组必填）")
        }
        if (entry.section == "rule-providers:" && !filled("behavior")) {
            missing.add("behavior（规则集必填：domain/ipcidr/classical）")
        }
        if (entry.section == "proxy-groups:" &&
            values["type"]?.trim()?.lowercase() == "relay"
        ) {
            missing.add("type（relay 组已被 mihomo 废弃，改用节点 dialer-proxy）")
        }
        return missing
    }

    private fun editEntry(design: NodeManageDesign, entry: ConfigYaml.Entry, isNew: Boolean) {
        val density = resources.displayMetrics.density
        val padding = (20 * density).toInt()
        val inputs = mutableListOf<Pair<String, EditText>>()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            addView(TextView(context).apply {
                text = "带 * 是必填，选填留空不写入。列表/嵌套字段填 YAML 文本（如 proxies 每行 - 节点名）。"
                textSize = 13f
            })
        }
        val multilineKeys = setOf(
            "proxies", "use", "health-check", "override", "header", "payload"
        )
        for (key in fieldsOf(entry)) {
            val required = key == "name" || key == "type" ||
                (entry.section == "rule-providers:" && key == "behavior")
            column.addView(TextView(this).apply {
                text = if (required) "$key *" else key
                textSize = 13f
            })
            val value = entry.values[key].orEmpty()
            val input = EditText(this).apply {
                setText(value)
                textSize = 14f
                if (key in multilineKeys || value.contains("\n")) {
                    typeface = android.graphics.Typeface.MONOSPACE
                    gravity = android.view.Gravity.TOP
                    minLines = 3
                    inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                } else {
                    maxLines = 1
                    inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_VARIATION_NORMAL
                }
            }
            column.addView(input)
            inputs.add(key to input)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (isNew) "新增" else "编辑 ${entry.name}")
            .setView(ScrollView(this).apply { addView(column) })
            .setPositiveButton(R.string.ok, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = inputs.map { (key, input) -> key to input.text.toString() }
                val valueMap = values.toMap()
                val missing = requiredOf(entry, valueMap)
                val name = valueMap["name"]?.trim().orEmpty()
                val duplicate = entries.any {
                    it.section == entry.section && it.name == name &&
                        (isNew || it.start != entry.start)
                }
                when {
                    missing.isNotEmpty() ->
                        toast(design, "必填参数没填：${missing.joinToString("、")}")
                    duplicate -> toast(design, "已有同名条目")
                    else -> {
                        val mapSection = entry.section in
                            setOf("proxy-providers:", "rule-providers:")
                        val text = ConfigYaml.buildEntry(values, mapSection)
                        val newYaml = if (isNew) {
                            ConfigYaml.addEntry(yaml, entry.section, text)
                        } else {
                            ConfigYaml.replaceEntry(yaml, entry, text)?.first
                        }
                        if (newYaml == null) {
                            toast(design, "YAML 不正确，检查字段写法")
                        } else {
                            dialog.dismiss()
                            save(design, newYaml, "已保存")
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun deleteEntry(design: NodeManageDesign, entry: ConfigYaml.Entry) {
        AlertDialog.Builder(this)
            .setTitle("删除")
            .setMessage("删除「${entry.name}」？引用它的地方需要自己改，内核校验不过不会保存。")
            .setPositiveButton(R.string.ok) { _, _ ->
                save(design, ConfigYaml.deleteEntry(yaml, entry), "已删除")
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun toast(design: NodeManageDesign, message: String) {
        launch { design.showToast(message, ToastDuration.Short) }
    }

    /** 写 pending 后 commit 内核校验，校验不过丢弃 pending，原配置不变。 */
    private fun save(design: NodeManageDesign, newYaml: String, doneMessage: String) {
        val active = profile ?: return
        if (saving) return
        saving = true
        launch {
            try {
                withProfile {
                    patch(active.uuid, active.name, active.source, active.interval)
                    val config = File(filesDir, "pending/${active.uuid}/config.yaml")
                    config.parentFile?.mkdirs()
                    withContext(Dispatchers.IO) { config.writeText(newYaml) }
                    commit(active.uuid, null)
                }
                design.showToast(doneMessage, ToastDuration.Short)
                reload(design)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Config manage save: $e", e)
                runCatching { withProfile { release(active.uuid) } }
                design.showExceptionToast(e)
                reload(design)
            } finally {
                saving = false
            }
        }
    }
}
