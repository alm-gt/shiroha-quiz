package com.yiqiu.shirohaquiz.plugins

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.ui.text.PluginAsset
import com.yiqiu.shirohaquiz.ui.text.PluginBundle

/**
 * 插件读取：工作区 `plugins/` 优先，未设置工作区或目录不存在时回退到 `assets/plugins/`。
 *
 * 安全与成本约束：
 * - 单个文件上限 256 KB，最多 40 个文件（防止有人把巨型 JS 丢进目录拖慢每次注入）；
 * - 只认 `.css` / `.js` 后缀，按文件名排序保证注入顺序稳定；
 * - 任何读取失败都只跳过该文件，不影响其它插件与公式渲染；
 * - 用户关掉的插件不参与注入（状态存在 `PluginSettings`，默认启用）。
 */
internal object PluginRepository {

    private const val MAX_BYTES = 256 * 1024
    private const val MAX_FILES = 40
    const val ASSET_PREFIX = "plugins/"

    enum class PluginType { CSS, JS }

    /** 设置页展示用的一条插件记录（不管启用与否都列出来，用户才有得选）。 */
    data class PluginEntry(
        val name: String,
        val type: PluginType,
        val enabled: Boolean
    )

    /** 当前插件来源，用于设置页文案。 */
    fun sourceLabel(context: Context): String =
        if (VaultWorkspace.pluginDirUri(context) != null) "工作区" else "内置"

    /** 列出全部插件文件（含已关闭的），按类型 + 文件名排序。 */
    fun listPlugins(context: Context): List<PluginEntry> {
        val names = vaultPluginNames(context).ifEmpty { assetPluginNames(context) }
        val states = PluginSettings.states(context)
        if (names.isNotEmpty()) PluginSettings.prune(context, names.toSet())
        return names.sorted().map { name ->
            PluginEntry(
                name = name,
                type = if (name.endsWith(".css", true)) PluginType.CSS else PluginType.JS,
                enabled = states[name] ?: true
            )
        }
    }

    /** 统计启用数量（样式 / 脚本）。 */
    fun enabledCounts(context: Context): Pair<Int, Int> {
        val entries = listPlugins(context)
        return entries.count { it.type == PluginType.CSS && it.enabled } to
            entries.count { it.type == PluginType.JS && it.enabled }
    }

    internal fun loadBundle(context: Context): PluginBundle {
        val fromVault = readFromVault(context)
        if (!fromVault.isEmpty) return fromVault
        return readFromAssets(context)
    }

    private fun readFromVault(context: Context): PluginBundle {
        val tree = VaultWorkspace.treeUri(context) ?: return PluginBundle.EMPTY
        val dir = VaultWorkspace.pluginDirUri(context) ?: return PluginBundle.EMPTY
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree,
            DocumentsContract.getDocumentId(dir)
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME
        )
        val entries = runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(1) ?: continue
                        if (!name.isPluginFile() || !PluginSettings.isEnabled(context, name)) continue
                        add(name to DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0)))
                    }
                }
            }
        }.getOrNull().orEmpty()

        val css = mutableListOf<PluginAsset>()
        val js = mutableListOf<PluginAsset>()
        entries.sortedBy { it.first }.take(MAX_FILES).forEach { (name, uri) ->
            val content = readText(context, uri) ?: return@forEach
            if (name.endsWith(".css", true)) css += PluginAsset(name, content) else js += PluginAsset(name, content)
        }
        return PluginBundle(css, js)
    }

    private fun readFromAssets(context: Context): PluginBundle {
        val names = assetPluginNames(context)
            .filter { PluginSettings.isEnabled(context, it) }
            .take(MAX_FILES)
        val css = mutableListOf<PluginAsset>()
        val js = mutableListOf<PluginAsset>()
        names.forEach { name ->
            val content = runCatching {
                context.assets.open("$ASSET_PREFIX$name").use { stream ->
                    val bytes = stream.readBytes()
                    if (bytes.size > MAX_BYTES) null else String(bytes, Charsets.UTF_8)
                }
            }.getOrNull() ?: return@forEach
            if (name.endsWith(".css", true)) css += PluginAsset(name, content) else js += PluginAsset(name, content)
        }
        return PluginBundle(css, js)
    }

    private fun vaultPluginNames(context: Context): List<String> {
        val tree = VaultWorkspace.treeUri(context) ?: return emptyList()
        val dir = VaultWorkspace.pluginDirUri(context) ?: return emptyList()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree,
            DocumentsContract.getDocumentId(dir)
        )
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext() && size < MAX_FILES) {
                        cursor.getString(0)?.takeIf { it.isPluginFile() }?.let(::add)
                    }
                }
            }
        }.getOrNull().orEmpty()
    }

    private fun assetPluginNames(context: Context): List<String> =
        runCatching { context.assets.list(ASSET_PREFIX.trimEnd('/'))?.toList().orEmpty() }
            .getOrDefault(emptyList())
            .filter { it.isPluginFile() }
            .sorted()

    private fun readText(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val bytes = stream.readBytes()
            if (bytes.isEmpty() || bytes.size > MAX_BYTES) null else String(bytes, Charsets.UTF_8)
        }
    }.getOrNull()

    private fun String.isPluginFile(): Boolean =
        (endsWith(".css", true) || endsWith(".js", true)) && length <= 128
}