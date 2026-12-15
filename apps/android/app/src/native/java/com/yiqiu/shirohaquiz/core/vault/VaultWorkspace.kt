package com.yiqiu.shirohaquiz.core.vault

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/**
 * 自定义工作区（Vault）。
 *
 * 用户通过 SAF（`OpenDocumentTree`）挑一个外部目录，我们只持有持久化读权限，
 * 不复制、不接管、不删除用户的文件；没设置时回退到 APK 内置的 `assets/plugins/`。
 *
 * 目录约定：`<工作区根>/plugins` 下的 `.css` 与 `.js`。
 */
object VaultWorkspace {

    private const val PREFS = "shiroha_vault"
    private const val KEY_TREE_URI = "tree_uri"
    const val PLUGIN_DIR = "plugins"
    const val INBOX_DIR = "inbox"

    /**
     * Round 13：MinerU 识别结果的专用导出目录。
     *
     * 单独开一个顶层目录，是为了让识别结果**不进 Inbox 自动导入链路**：
     * `InboxImporter` 只扫 `inbox/` 顶层，其他目录天然不参与扫描，所以这里放 md/docx/图片
     * 既不会被误当题库导入，也不必改动已有的扫描逻辑。需要导入题库时走「用于题库导入」按钮。
     */
    const val OCR_DIR = "ocr"

    fun treeUri(context: Context): Uri? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TREE_URI, null)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        val canRead = context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        return uri.takeIf { canRead }
    }

    /** 保存并持久化授权；失败返回 false（例如用户拒绝对话框或设备不支持）。 */
    fun setTreeUri(context: Context, uri: Uri): Boolean {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val granted = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        }.getOrElse {
            // 某些 ROM 只给临时授权，仍然允许本次使用，但不写入持久化标记
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, flags)
                true
            }.getOrDefault(false)
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TREE_URI, uri.toString())
            .commit() && (granted || context.contentResolver.persistedUriPermissions.isNotEmpty())
    }

    fun clear(context: Context) {
        treeUri(context)?.let { uri ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_TREE_URI).commit()
    }

    /** 展示用：把 tree uri 的最后一段（通常是被 URL 编码的目录名）解码出来。 */
    fun displayName(context: Context, uri: Uri? = treeUri(context)): String? {
        if (uri == null) return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val raw = docId.substringAfterLast(':').ifBlank { docId.substringAfterLast('/') }
        return Uri.decode(raw).ifBlank { null }
    }

    /**
     * 测试注入点：单测没有 DocumentsProvider，用一个内存实现替掉 SAF。
     * 生产路径永远为 null，行为不变。
     */
    @Volatile
    internal var testFs: WorkspaceFs? = null

    /** 工作区的文件系统视图；没设置工作区时返回 null。 */
    fun workspaceFs(context: Context): WorkspaceFs? =
        testFs ?: treeUri(context)?.let { SafWorkspaceFs(context, it) }

    /** 确保工作区下的某个子目录存在（例如 inbox / plugins），返回其 docUri。 */
    fun ensureDirUri(context: Context, name: String): Uri? {
        val tree = treeUri(context) ?: return null
        val fs = SafWorkspaceFs(context, tree)
        val docId = fs.ensureDir(name) ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(tree, docId)
    }

    /** 写入工作区 `plugins/<name>`；未设置工作区或写入失败返回 false。 */
    fun writePluginFile(context: Context, name: String, bytes: ByteArray): Boolean {
        val tree = treeUri(context) ?: return false
        if (name.contains('/') || name.contains('\\')) return false
        return SafWorkspaceFs(context, tree).writeFile(PLUGIN_DIR, name, bytes)
    }

    /** 工作区里的 plugins 目录；没设置工作区时返回 null。 */
    fun pluginDirUri(context: Context): Uri? {
        val tree = treeUri(context) ?: return null
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId)
        val resolver = context.contentResolver
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        return runCatching {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)
                    val mime = cursor.getString(2)
                    if (name.equals(PLUGIN_DIR, ignoreCase = true) &&
                        mime == DocumentsContract.Document.MIME_TYPE_DIR
                    ) {
                        return@use DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0))
                    }
                }
                null
            }
        }.getOrNull()
    }
}