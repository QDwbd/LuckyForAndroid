package lucky

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.core.content.getSystemService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import lucky.design.R
import lucky.service.model.Profile
import lucky.util.withProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.coroutines.resume

suspend fun Context.importNodeLink(text: String?): UUID? {
    return when (val result = NodeLink.parse(text) ?: return null) {
        is NodeLink.Result.Nodes ->
            addNodes(result.name, result.entries, subscriptionUrl = null)
        is NodeLink.Result.YamlConfig -> {

            when (askChoice(R.string.yaml_choice_title)) {
                true -> addNodes(result.name, result.entries, subscriptionUrl = null)
                false -> createWholeProfile(result.name, result.wholeYaml)
                null -> null
            }
        }
        is NodeLink.Result.Subscription -> {

            when (askChoice(R.string.subscription_choice_title)) {
                true -> {

                    val content = fetchSubscription(result.url) ?: return null
                    when (val parsed = NodeLink.parse(content)) {
                        is NodeLink.Result.Nodes ->
                            addNodes(parsed.name, parsed.entries, result.url)

                        is NodeLink.Result.YamlConfig ->
                            addNodes(parsed.name, parsed.entries, result.url)
                        else -> null
                    }
                }
                false -> {

                    withProfile {
                        create(Profile.Type.Url, "订阅").also {
                            patch(it, "订阅", result.url, 0)
                            commit(it, null)
                        }
                    }
                }
                null -> null
            }
        }
    }
}

private suspend fun Context.addNodes(
    name: String,
    entries: String,
    subscriptionUrl: String?
): UUID? {
    val active = withProfile { queryActive() }
    val yaml = if (active != null && active.imported) readImportedConfig(active.uuid) else ""
    if (active == null || yaml.isBlank())
        return createTemplateProfile(name, entries, subscriptionUrl)

    if (active.type == Profile.Type.File)
        return mergeIntoProfile(active, yaml, entries, subscriptionUrl)

    if (!askClone(active.name)) return null
    val cloneUuid = withProfile { clone(active.uuid) }
    try {
        val clone = Profile(
            cloneUuid, active.name, Profile.Type.File, "", false,
            0, 0, 0, 0, 0, 0, true, false
        )
        val uuid = mergeIntoProfile(clone, yaml, entries, subscriptionUrl)
        withProfile { queryByUUID(cloneUuid)?.let { setActive(it) } }
        return uuid
    } catch (e: Exception) {
        runCatching { withProfile { release(cloneUuid) } }
        throw e
    }
}

private suspend fun Context.mergeIntoProfile(
    profile: Profile,
    yaml: String,
    entries: String,
    subscriptionUrl: String?
): UUID {
    val (merged, names) = NodeYaml.addNodes(yaml, entries)
        ?: throw IllegalStateException("当前配置格式不支持添加节点")
    try {
        withProfile {
            patch(profile.uuid, profile.name, profile.source, profile.interval)
            val config = File(filesDir, "pending/${profile.uuid}/config.yaml")
            config.parentFile?.mkdirs()
            withContext(Dispatchers.IO) { config.writeText(merged) }
            commit(profile.uuid, null)
        }
    } catch (e: Exception) {
        runCatching { withProfile { release(profile.uuid) } }
        throw e
    }
    recordSubscription(profile.uuid, yaml, subscriptionUrl, names)
    return profile.uuid
}

private suspend fun Context.createTemplateProfile(
    name: String,
    entries: String,
    subscriptionUrl: String?
): UUID? {
    val (deduped, names) = NodeYaml.dedupeEntries(entries, emptySet()) ?: return null
    val template = assets.open("node-template.yaml").bufferedReader().readText()
    val yaml = NodeLink.templateYaml(deduped, names, template)
    val uuid = createWholeProfile(name, yaml)
    recordSubscription(uuid, "", subscriptionUrl, names)
    return uuid
}

private suspend fun Context.createWholeProfile(name: String, yaml: String): UUID =
    withProfile {
        create(Profile.Type.File, name).also { uuid ->

            val config = File(filesDir, "pending/$uuid/config.yaml")
            config.parentFile?.mkdirs()
            config.writeText(yaml)
            commit(uuid, null)
        }
    }

private suspend fun Context.readImportedConfig(uuid: UUID): String =
    withContext(Dispatchers.IO) {
        File(filesDir, "imported/$uuid/config.yaml")
            .takeIf { it.exists() }?.readText().orEmpty()
    }

private const val SUBSCRIPTION_PREFS = "subscription_sources"

private data class SubscriptionSource(val url: String, val names: List<String>?)

private fun Context.loadSubscriptionSources(uuid: UUID): List<SubscriptionSource> {
    val raw = getSharedPreferences(SUBSCRIPTION_PREFS, Context.MODE_PRIVATE)
        .getString(uuid.toString(), null) ?: return emptyList()
    if (!raw.startsWith("{")) return listOf(SubscriptionSource(raw, null))
    return try {
        val subs = JSONObject(raw).optJSONArray("subs") ?: return emptyList()
        (0 until subs.length()).map { i ->
            val item = subs.getJSONObject(i)
            val names = item.optJSONArray("names")?.let { array ->
                (0 until array.length()).map { array.getString(it) }
            }
            SubscriptionSource(item.getString("url"), names)
        }
    } catch (e: Exception) {
        emptyList()
    }
}

private fun Context.saveSubscriptionSources(
    uuid: UUID,
    sources: List<SubscriptionSource>
) {
    val subs = JSONArray()
    sources.forEach { source ->
        val item = JSONObject().put("url", source.url)
        source.names?.let { item.put("names", JSONArray(it)) }
        subs.put(item)
    }
    getSharedPreferences(SUBSCRIPTION_PREFS, Context.MODE_PRIVATE)
        .edit().putString(uuid.toString(), JSONObject().put("subs", subs).toString())
        .apply()
}

private fun Context.recordSubscription(
    uuid: UUID,
    yamlBefore: String,
    subscriptionUrl: String?,
    addedNames: List<String>
) {
    var sources = loadSubscriptionSources(uuid).map { source ->
        if (source.names == null)
            source.copy(names = NodeYaml.parse(yamlBefore).map { it.name })
        else source
    }
    if (subscriptionUrl != null) {
        sources = sources.filter { it.url != subscriptionUrl } +
            SubscriptionSource(subscriptionUrl, addedNames)
    }
    if (sources.isNotEmpty()) saveSubscriptionSources(uuid, sources)
}

fun Context.subscriptionSource(uuid: UUID): String? =
    loadSubscriptionSources(uuid).firstOrNull()?.url

fun Context.clearSubscriptionSource(uuid: UUID) {
    getSharedPreferences(SUBSCRIPTION_PREFS, Context.MODE_PRIVATE)
        .edit().remove(uuid.toString()).apply()
}

suspend fun Context.updateNodesOnlyProfile(uuid: UUID, name: String): Boolean {
    val sources = loadSubscriptionSources(uuid)
    if (sources.isEmpty()) return false
    val profile = withProfile { queryByUUID(uuid) } ?: return false
    if (profile.type != Profile.Type.File) return false
    val yaml = readImportedConfig(uuid)
    if (yaml.isBlank()) return false

    val fetched = sources.map { source ->
        val content = fetchSubscription(source.url) ?: return false
        val entries = when (val parsed = NodeLink.parse(content)) {
            is NodeLink.Result.Nodes -> parsed.entries
            is NodeLink.Result.YamlConfig -> parsed.entries
            else -> return false
        }
        source to entries
    }

    val oldNames = if (sources.any { it.names == null })
        NodeYaml.parse(yaml).map { it.name }
    else sources.flatMap { it.names.orEmpty() }
    var stripped = yaml
    for (oldName in oldNames) {
        val node = NodeYaml.parse(stripped).firstOrNull { it.name == oldName }
            ?: continue
        stripped = NodeYaml.delete(stripped, node)
    }

    val allEntries = fetched.joinToString("\n") { it.second.trimEnd() }
    val (merged, names) = NodeYaml.addNodes(stripped, allEntries) ?: return false
    try {
        withProfile {
            patch(uuid, name, profile.source, profile.interval)
            val config = File(filesDir, "pending/$uuid/config.yaml")
            config.parentFile?.mkdirs()
            withContext(Dispatchers.IO) { config.writeText(merged) }
            commit(uuid, null)
        }
    } catch (e: Exception) {
        runCatching { withProfile { release(uuid) } }
        throw e
    }

    var offset = 0
    val updated = fetched.map { (source, entries) ->
        val count = NodeYaml.entryNames(entries).size
        val sourceNames = names.subList(offset, minOf(offset + count, names.size))
        offset += count
        SubscriptionSource(source.url, sourceNames)
    }
    saveSubscriptionSources(uuid, updated)
    return true
}

private suspend fun Context.askChoice(titleRes: Int): Boolean? =
    withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            AlertDialog.Builder(this@askChoice)
                .setTitle(titleRes)
                .setItems(
                    arrayOf(
                        getString(R.string.subscription_choice_nodes),
                        getString(R.string.subscription_choice_whole)
                    )
                ) { _, which ->
                    if (cont.isActive) cont.resume(which == 0)
                }
                .setNegativeButton(R.string.cancel) { _, _ ->
                    if (cont.isActive) cont.resume(null)
                }
                .setOnDismissListener {
                    if (cont.isActive) cont.resume(null)
                }
                .show()
        }
    }

private suspend fun Context.askClone(profileName: String): Boolean =
    withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            AlertDialog.Builder(this@askClone)
                .setTitle("当前配置不能直接修改")
                .setMessage(
                    "当前配置「$profileName」更新会覆盖手动修改，不能直接加节点。" +
                        "克隆为文件配置、添加节点并切换过去？原配置不动。"
                )
                .setPositiveButton("克隆添加") { _, _ ->
                    if (cont.isActive) cont.resume(true)
                }
                .setNegativeButton(R.string.cancel) { _, _ ->
                    if (cont.isActive) cont.resume(false)
                }
                .setOnDismissListener {
                    if (cont.isActive) cont.resume(false)
                }
                .show()
        }
    }

private suspend fun fetchSubscription(url: String): String? = withContext(Dispatchers.IO) {
    try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000

        conn.setRequestProperty("User-Agent", "Shadowrocket/2.2.45")
        conn.inputStream.bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        null
    }
}

fun Context.clipboardText(): String? {
    val clipboard = getSystemService<ClipboardManager>() ?: return null
    val clip: ClipData = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    return clip.getItemAt(0).coerceToText(this)?.toString()
}
