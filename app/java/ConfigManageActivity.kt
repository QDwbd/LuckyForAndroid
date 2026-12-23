package lucky

import android.app.AlertDialog
import lucky.common.util.intent
import lucky.design.NodeManageDesign
import lucky.design.R
import lucky.service.ProfileOverlay
import lucky.service.model.Profile

class ConfigManageActivity : YamlManageActivity() {
    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_GROUP = "group"
        const val MODE_PROVIDER = "provider"
    }

    private var entries: List<ConfigYaml.Entry> = emptyList()
    // (section, name) pairs the user added on a subscription profile;
    // kept in ProfileOverlay and re-merged after every subscription update.
    private var overlayNames: Set<Pair<String, String>> = emptySet()
    private val mode: String get() = intent.getStringExtra(EXTRA_MODE) ?: MODE_GROUP

    override suspend fun main() {
        val title = when (mode) {
            MODE_PROVIDER -> "外部资源管理"
            else -> "策略组管理"
        }
        // The custom activity bar reads context.title when the design is
        // created; the manifest label is fixed to 策略组管理 for both modes.
        setTitle(title)
        val design = NodeManageDesign(this, title)
        setContentDesign(design)
        design.onNodeClick = { index -> entries.getOrNull(index)?.let { onEntry(it) } }
        design.onAddClick = { onAdd() }
        if (mode == MODE_PROVIDER) {
            design.onSecondaryClick = {
                startActivity(ProvidersActivity::class.intent)
            }
        }
        reload(design)
    }

    override suspend fun reload(design: NodeManageDesign) {
        if (mode == MODE_PROVIDER) {
            design.showSecondaryButton(getString(R.string.tool_update_rules))
        }
        val active = loadActiveYaml(design) ?: return
        entries = when (mode) {
            MODE_PROVIDER ->
                ConfigYaml.parseMap(yaml, "proxy-providers:") +
                    ConfigYaml.parseMap(yaml, "rule-providers:")
            else -> ConfigYaml.parseList(yaml, "proxy-groups:")
        }
        overlayNames = if (active.type == Profile.Type.File) emptySet()
        else ProfileOverlay.names(this, active.uuid)
        design.showMessage(
            when {
                entries.isEmpty() && active.type != Profile.Type.File ->
                    "当前配置「${active.name}」还没有${if (mode == MODE_PROVIDER) "外部资源" else "策略组"}，点上方按钮新增。自己新增的内容会在订阅更新后自动保留，节点照常更新。"
                entries.isEmpty() ->
                    "当前配置「${active.name}」还没有${if (mode == MODE_PROVIDER) "外部资源" else "策略组"}，点上方按钮新增。"
                active.type != Profile.Type.File ->
                    "当前配置「${active.name}」共 ${entries.size} 项。这是订阅配置：本地新增的（标「本地」）订阅更新后自动保留；订阅自带的也能删改，更新后会恢复原样。"
                else ->
                    "当前配置「${active.name}」共 ${entries.size} 项，点条目编辑或删除。"
            }
        )
        design.showNodes(entries.map { entry ->
            NodeManageDesign.Item(
                entry.name.ifEmpty { "(未命名)" } +
                    if (isOverlay(entry)) "（本地）" else "",
                subtitleOf(entry)
            )
        })
        design.showAddButton(
            if (mode == MODE_PROVIDER) "新增规则集" else "新增策略组"
        )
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

    private fun isOverlay(entry: ConfigYaml.Entry): Boolean =
        (entry.section to entry.name) in overlayNames

    private fun onEntry(entry: ConfigYaml.Entry) {
        val design = design ?: return
        if (saving) return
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
        if (saving) return
        if (mode == MODE_PROVIDER) {
            AlertDialog.Builder(this)
                .setTitle("新增规则集")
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
        val multilineKeys = setOf(
            "proxies", "use", "health-check", "override", "header", "payload"
        )
        showEditForm(
            title = if (isNew) "新增" else "编辑 ${entry.name}",
            hint = "带 * 是必填，选填留空不写入。列表/嵌套字段填 YAML 文本（如 proxies 每行 - 节点名）。",
            fields = fieldsOf(entry).map { key ->
                val value = entry.values[key].orEmpty()
                FormField(
                    key = key,
                    value = value,
                    required = key == "name" || key == "type" ||
                        (entry.section == "rule-providers:" && key == "behavior"),
                    multiline = key in multilineKeys || value.contains("\n"),
                )
            },
        ) { values ->
            val valueMap = values.toMap()
            val missing = requiredOf(entry, valueMap)
            val name = valueMap["name"]?.trim().orEmpty()
            val duplicate = entries.any {
                it.section == entry.section && it.name == name &&
                    (isNew || it.start != entry.start)
            }
            when {
                missing.isNotEmpty() -> {
                    toast(design, "必填参数没填：${missing.joinToString("、")}")
                    false
                }
                duplicate -> {
                    toast(design, "已有同名条目")
                    false
                }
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
                        false
                    } else {
                        // On a subscription profile, new entries and
                        // edits to local (overlay) entries are recorded
                        // in the overlay so they are re-merged after
                        // every subscription update; roll back if saving
                        // fails validation, so a bad entry cannot poison
                        // updates. Edits to subscription built-in entries
                        // only touch the current config.yaml and are
                        // never recorded, so the next update restores
                        // them as the subscription provides.
                        val active = profile
                        val subscription = active != null &&
                            active.type != Profile.Type.File
                        val local = isNew || isOverlay(entry)
                        val rollback = if (active != null && subscription && local) {
                            val snapshot = ProfileOverlay.readRaw(this, active.uuid)
                            ProfileOverlay.put(
                                this, active.uuid, entry.section,
                                if (isNew) null else entry.name, name, text
                            )
                            ({ ProfileOverlay.restoreRaw(this, active.uuid, snapshot) })
                        } else null
                        val doneMessage = if (isNew && rollback != null) {
                            val kind = when (entry.section) {
                                "proxy-groups:" -> "本地策略组"
                                "proxy-providers:" -> "本地节点订阅"
                                else -> "本地规则集"
                            }
                            "已添加$kind，订阅更新后会自动保留"
                        } else if (subscription && !local) {
                            "已修改，订阅更新后会恢复"
                        } else "已保存"
                        save(design, newYaml, doneMessage, "Config manage", rollback)
                        true
                    }
                }
            }
        }
    }

    private fun deleteEntry(design: NodeManageDesign, entry: ConfigYaml.Entry) {
        val active = profile
        val subscription = active != null && active.type != Profile.Type.File
        val local = isOverlay(entry)
        showDeleteConfirm(
            "删除",
            "删除「${entry.name}」？引用它的地方需要自己改，内核校验不过不会保存。" +
                if (subscription && !local) "这是订阅自带内容，订阅更新后会恢复。" else ""
        ) {
            // Only local entries are removed from the overlay; deleting
            // a subscription built-in entry touches just the current
            // config.yaml, so the next update brings it back.
            val rollback = if (active != null && subscription && local) {
                val snapshot = ProfileOverlay.readRaw(this, active.uuid)
                ProfileOverlay.remove(this, active.uuid, entry.section, entry.name)
                ({ ProfileOverlay.restoreRaw(this, active.uuid, snapshot) })
            } else null
            save(
                design, ConfigYaml.deleteEntry(yaml, entry),
                if (subscription && !local) "已删除，订阅更新后会恢复" else "已删除",
                "Config manage", rollback
            )
        }
    }
}
