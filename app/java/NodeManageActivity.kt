package lucky

import android.app.AlertDialog
import lucky.design.NodeManageDesign
import lucky.design.R
import lucky.service.model.Profile

/** 工具页「节点管理」：编辑/删除当前配置的单个节点，改名/删除同步策略组引用。 */
class NodeManageActivity : YamlManageActivity() {
    private var nodes: List<NodeYaml.Node> = emptyList()

    override suspend fun main() {
        val design = NodeManageDesign(this)
        setContentDesign(design)
        design.onNodeClick = { index -> nodes.getOrNull(index)?.let { onNode(it) } }
        reload(design)
    }

    override suspend fun reload(design: NodeManageDesign) {
        val active = loadActiveYaml(design) ?: return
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
        if (!ensureEditable(design, "订阅配置不能直接改节点，先克隆为文件配置")) return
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
        showEditForm(
            title = "编辑节点",
            hint = "带 * 是必填，选填留空不写入。嵌套字段填 YAML 文本。",
            fields = NodeYaml.editFields(yaml, node).map {
                FormField(it.key, it.value, it.required, it.multiline)
            },
        ) { values ->
            val valueMap = values.toMap()
            val missing = NodeYaml.missingRequired(
                valueMap["type"].orEmpty().trim(), valueMap
            )
            val replaced = if (missing.isEmpty()) {
                NodeYaml.replaceEntry(yaml, node, NodeYaml.buildEntry(values))
            } else null
            when {
                missing.isNotEmpty() -> {
                    toast(design, "必填参数没填：${missing.joinToString("、")}")
                    false
                }
                replaced == null -> {
                    toast(design, "YAML 不正确，检查嵌套字段写法")
                    false
                }
                nodes.any { it !== node && it.name == replaced.second } -> {
                    toast(design, "已有同名节点")
                    false
                }
                else -> {
                    save(design, replaced.first, "节点已保存", "Node manage")
                    true
                }
            }
        }
    }

    private fun deleteNode(design: NodeManageDesign, node: NodeYaml.Node) {
        if (nodes.size <= 1) {
            toast(design, "不能删除最后一个节点")
            return
        }
        showDeleteConfirm(
            "删除节点",
            "删除「${node.name}」？策略组里的引用会一起移除。"
        ) {
            save(design, NodeYaml.delete(yaml, node), "节点已删除", "Node manage")
        }
    }
}
