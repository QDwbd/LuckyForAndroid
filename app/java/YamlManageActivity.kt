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
 * 配置 YAML 管理页共用骨架（节点管理 / 策略组与 Provider 管理）：
 * 加载当前配置、字段表单弹窗、删除确认、pending+commit 内核校验保存。
 * 子类只负责条目解析、字段定义与校验规则。
 */
abstract class YamlManageActivity : BaseActivity<NodeManageDesign>() {
    protected var profile: Profile? = null
    protected var yaml: String = ""
    protected var saving = false
        private set

    protected abstract suspend fun reload(design: NodeManageDesign)

    /**
     * 加载当前选中配置的 config.yaml 到 [yaml]，返回该配置；
     * 没有选中配置时提示并返回 null。
     */
    protected suspend fun loadActiveYaml(design: NodeManageDesign): Profile? {
        val active = withProfile { queryActive() }
        profile = active
        if (active == null || !active.imported) {
            design.showMessage("还没有选中的配置，先去首页选择配置。")
            design.showNodes(emptyList())
            return null
        }
        yaml = withContext(Dispatchers.IO) {
            File(filesDir, "imported/${active.uuid}/config.yaml")
                .takeIf { it.exists() }?.readText().orEmpty()
        }
        return active
    }

    /** 正在保存或非文件配置时提示并返回 false（订阅配置不能直接改）。 */
    protected fun ensureEditable(design: NodeManageDesign, message: String): Boolean {
        if (saving) return false
        if (profile?.type != Profile.Type.File) {
            toast(design, message)
            return false
        }
        return true
    }

    protected fun toast(design: NodeManageDesign, message: String) {
        launch { design.showToast(message, ToastDuration.Short) }
    }

    protected data class FormField(
        val key: String,
        val value: String,
        val required: Boolean,
        val multiline: Boolean,
    )

    /**
     * 全字段编辑表单弹窗：带 * 必填、选填留空不写入、多行字段等宽字体。
     * onSubmit 收到全部字段值，返回 true 时关闭弹窗（校验不过返回 false 留在弹窗）。
     */
    protected fun showEditForm(
        title: String,
        hint: String,
        fields: List<FormField>,
        onSubmit: (List<Pair<String, String>>) -> Boolean,
    ) {
        val density = resources.displayMetrics.density
        val padding = (20 * density).toInt()
        val inputs = mutableListOf<Pair<String, EditText>>()
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding / 2, padding, 0)
            addView(TextView(context).apply {
                text = hint
                textSize = 13f
            })
        }
        for (field in fields) {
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
            .setTitle(title)
            .setView(ScrollView(this).apply { addView(column) })
            .setPositiveButton(R.string.ok, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val values = inputs.map { (key, input) -> key to input.text.toString() }
                if (onSubmit(values)) dialog.dismiss()
            }
        }
        dialog.show()
    }

    protected fun showDeleteConfirm(title: String, message: String, onConfirm: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.ok) { _, _ -> onConfirm() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** 写 pending 后 commit 内核校验，校验不过丢弃 pending，原配置不变。 */
    protected fun save(
        design: NodeManageDesign,
        newYaml: String,
        doneMessage: String,
        logTag: String,
    ) {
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
                Log.w("$logTag save: $e", e)
                runCatching { withProfile { release(active.uuid) } }
                design.showExceptionToast(e)
                reload(design)
            } finally {
                saving = false
            }
        }
    }
}
