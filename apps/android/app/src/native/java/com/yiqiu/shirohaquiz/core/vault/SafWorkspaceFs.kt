package com.yiqiu.shirohaquiz.core.vault

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.util.Locale

/**
 * SAF 版工作区文件系统。
 *
 * 只做四件事：列出子项、按名字找子目录（可选创建）、读、写。
 * 所有 SAF 调用都包在 `runCatching` 里——外部存储随时可能被拔出、被撤销授权，
 * 一次 IO 失败不应该把调用方（后台扫描 / HTTP 服务）一起带走。
 */
class SafWorkspaceFs(
    private val context: Context,
    private val tree: Uri
) : WorkspaceFs {

    private val resolver get() = context.contentResolver

    private val rootDocId: String? =
        runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()

    private data class Child(
        val docId: String,
        val name: String,
        val mime: String,
        val lastModified: Long,
        val size: Long
    ) {
        val isDirectory: Boolean get() = mime == DocumentsContract.Document.MIME_TYPE_DIR
    }

    override fun listFiles(dir: String): List<WorkspaceFs.FileEntry> {
        val docId = dirDocId(dir, create = false) ?: return emptyList()
        return children(docId)
            .filterNot { it.isDirectory }
            .map { WorkspaceFs.FileEntry(it.name, "$dir/${it.name}", it.lastModified, it.size) }
    }

    override fun read(path: String): ByteArray? {
        val uri = fileUri(path) ?: return null
        return runCatching {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
    }

    override fun exists(path: String): Boolean {
        val dir = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        if (name.isBlank()) return dirDocId(dir, create = false) != null
        val docId = dirDocId(dir, create = false) ?: return false
        return children(docId).any { it.name.equals(name, ignoreCase = true) }
    }

    override fun write(path: String, bytes: ByteArray): Boolean {
        val dir = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        return writeFile(dir, name, bytes)
    }

    /** 覆盖（或新建）`dir/name`；成功返回 true。 */
    fun writeFile(dir: String, name: String, bytes: ByteArray, mime: String? = null): Boolean {
        val parentId = dirDocId(dir, create = true) ?: return false
        val existing = children(parentId).firstOrNull { it.name.equals(name, ignoreCase = true) }
        val type = mime ?: mimeOf(name)
        val targetUri = if (existing != null) {
            DocumentsContract.buildDocumentUriUsingTree(tree, existing.docId)
        } else {
            runCatching { DocumentsContract.createDocument(resolver, documentUri(parentId), type, name) }
                .getOrNull() ?: return false
        }
        return runCatching {
            resolver.openOutputStream(targetUri, "wt")?.use { it.write(bytes) }
            true
        }.getOrDefault(false)
    }

    /** 确保某个子目录存在，返回其 docId；无法创建时返回 null。 */
    fun ensureDir(dir: String): String? = dirDocId(dir, create = true)

    fun fileUri(path: String): Uri? {
        val dir = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        val docId = dirDocId(dir, create = false) ?: return null
        val child = children(docId).firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(tree, child.docId)
    }

    private fun documentUri(docId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, docId)

    private fun dirDocId(dir: String, create: Boolean): String? {
        val root = rootDocId ?: return null
        val segments = dir.split('/').filter { it.isNotBlank() }
        var current = root
        for (segment in segments) {
            val existing = children(current).firstOrNull {
                it.isDirectory && it.name.equals(segment, ignoreCase = true)
            }
            if (existing != null) {
                current = existing.docId
                continue
            }
            if (!create) return null
            val created = runCatching {
                DocumentsContract.createDocument(
                    resolver,
                    documentUri(current),
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    segment
                )
            }.getOrNull() ?: return null
            current = runCatching { DocumentsContract.getDocumentId(created) }.getOrNull() ?: return null
        }
        return current
    }

    private fun children(parentDocId: String): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE
        )
        return runCatching {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        add(
                            Child(
                                docId = docId,
                                name = name,
                                mime = cursor.getString(2).orEmpty(),
                                lastModified = if (cursor.isNull(3)) 0L else cursor.getLong(3),
                                size = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                            )
                        )
                    }
                }
            }
        }.getOrNull().orEmpty()
    }

    private fun mimeOf(name: String): String = when (name.lowercase(Locale.ROOT).substringAfterLast('.')) {
        "css" -> "text/css"
        "js" -> "application/javascript"
        "json" -> "application/json"
        "txt", "md", "csv" -> "text/plain"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        // Round 13：识别结果导出 png/jpg/webp 时不要再落到 octet-stream，否则部分文件管理器不认
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        else -> "application/octet-stream"
    }
}