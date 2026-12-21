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

/** 工具页「节点管理」：编辑/删除当前配置的单个节点，改名/删除同步策略组引用。 */
class NodeManageActivity : BaseActivity<NodeManageDesign>() {
    private var profile: Profile? = null
    private var yaml: String = ""
    private var nodes: List<NodeYaml.Node> = emptyList()
    private var saving = false

    override suspend fun main() {
        val design = NodeManageDesign(this)
        setContentDesign(design)
        design.onNodeClick = { index -> nodes.getOrNull(index)?.let { onNode(it) } }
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
        nodes = NodeYaml.parse(yaml)
        design.showMessage(
            when {
                nodes.isEmpty() -> "当前配置「${active.name}」没有可管理的节点（proxies 为空或来自订阅提供者）。"
                active.type != Profile.Type.File ->
                    "当前配置「${active.name}」共 ${nodes.size} 个节点。这是订阅配置，更新会覆盖手动修改，不能直接改节点；在配置列表克隆为文件配置后可编辑。"
                else -> "当前配置「${active.name}」共 ${nodes.size} 个节点，点节点编辑或删除。"
            }
        )
        design.showNodes(nodes.map {
            NodeManageDesign.Item(
                it.name,
                listOf(it.type, it.server, it.port).filter { part -> part.isNotEmpty() }
                    .joinToString(" · ")
            )
        })
    }

    private fun onNode(node: NodeYaml.Node) {
        val design = design ?: return
        if (saving) return
        if (profile?.type != Profile.Type.File) {
            toast(design, "订阅配置不能直接改节点，先克隆为文件配置")
            return
        }
        AlertDialog.Builder(this)
            .setTitle(node.name)
            .setItems(arrayOf("编辑节点", "删除节点")) { _, which ->
                when (which) {
                    0 -> editNode(design, node)
                    1 -> deleteNode(design, node)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /**
     * 编辑节点：按协议显示全部字段表单（对照 mihomo 内核字段）。
     * 带 * 必填，没填保存时提示缺哪个；选填留空不写入。
     * 嵌套字段（ws-opts 等）是多行 YAML 文本。
     */
    private fun editNode(design: NodeManageDesign, node: NodeYaml.Node) {
        val density = resources.displayMetrics.density
        val padding = (20 * density).toInt()
        val inputs = mutableListOf<Pair<String, EditText>>()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            addView(TextView(context).apply {
                text = "带 * 是必填，选填留空不写入。嵌套字段填 YAML 文本。"
                textSize = 13f
            })
        }
        for (field in NodeYaml.editFields(yaml, node)) {
            column.addView(TextView(this).apply {
                text = if (field.required) "${field.key} *" else field.key
                textSize = 13f
            })
            val input = EditText(this).apply {
                setText(field.value)
                textSize = 14f
                if (field.multiline) {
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
            inputs.add(field.key to input)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("编辑节点")
            .setView(ScrollView(this).apply { addView(column) })
            .setPositiveButton(R.string.ok, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = inputs.map { (key, input) ->
                    key to input.text.toString()
                }
                val valueMap = values.toMap()
                val missing = NodeYaml.missingRequired(
                    valueMap["type"].orEmpty().trim(), valueMap
                )
                val replaced = if (missing.isEmpty()) {
                    NodeYaml.replaceEntry(yaml, node, NodeYaml.buildEntry(values))
                } else null
                when {
                    missing.isNotEmpty() ->
                        toast(design, "必填参数没填：${missing.joinToString("、")}")
                    replaced == null ->
                        toast(design, "YAML 不正确，检查嵌套字段写法")
                    nodes.any { it !== node && it.name == replaced.second } ->
                        toast(design, "已有同名节点")
                    else -> {
                        dialog.dismiss()
                        save(design, replaced.first, "节点已保存")
                    }
                }
            }
        }
        dialog.show()
    }

    private fun deleteNode(design: NodeManageDesign, node: NodeYaml.Node) {
        if (nodes.size <= 1) {
            toast(design, "不能删除最后一个节点")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("删除节点")
            .setMessage("删除「${node.name}」？策略组里的引用会一起移除。")
            .setPositiveButton(R.string.ok) { _, _ ->
                save(design, NodeYaml.delete(yaml, node), "节点已删除")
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
                Log.w("Node manage save: $e", e)
                runCatching { withProfile { release(active.uuid) } }
                design.showExceptionToast(e)
                reload(design)
            } finally {
                saving = false
            }
        }
    }
}
