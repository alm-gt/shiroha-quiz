package com.yiqiu.shirohaquiz.document

import android.content.Context
import com.yiqiu.shirohaquiz.core.export.DocxWriter
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.core.vault.WorkspaceFs
import com.yiqiu.shirohaquiz.importer.assets.QuestionImageMarker
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 把识别结果落到工作区的专用导出目录 `ocr/`（Round 12 起，Round 13 扩为多格式并迁出 inbox）。
 *
 * 为什么落盘而不是直接建题库：
 * 1. 用户可能只想留存文本、稍后再整理，MinerU 的 Markdown 里表格与公式结构不适合硬塞进题库解析器；
 * 2. 落成 md/docx/图片三件套后，用户在任何文件管理器里都能直接用、能拖去别处；
 * 3. 题库写入必须经过用户确认，这是本轮硬约束（需要导入时走「用于题库导入」按钮）。
 *
 * Round 13 的落盘约定（对应「图片不能丢」+「不进 Inbox 扫描」两条诉求）：
 * ```
 * ocr/                                   <- 专用导出目录，InboxImporter 不扫这里
 *   OCR_作业_20261215_101500/            <- 每个文档一个独立目录
 *     OCR_作业_20261215_101500.md        <- 图片用相对路径 image/xxx.png 引用
 *     OCR_作业_20261215_101500.docx      <- 同一份内容，图片已嵌入
 *     image/img_0001.png                 <- 该文档独占的图片
 * ```
 * 之所以放进独立的顶层目录 `ocr/` 而不是 `inbox/`：`InboxImporter.plan()` 只扫 `inbox/` 顶层
 * （`SafWorkspaceFs.listFiles` 会过滤目录），识别结果里的 docx/png 不应该被自动当成题库导入；
 * 需要导入题库时仍走「用于题库导入」按钮，两条链路互不干扰，扫描逻辑一行不用改。
 *
 * 文件名带秒级时间戳，同一批次内同名文件靠 `_2`、`_3` 后缀避让；
 * 已存在的同名文件不覆盖，宁可多出一个副本也不悄悄改用户的数据。
 */
object OcrMarkdownSaver {

    /** 一个文档的待导出内容：正文 + 该文档自己的图片 + 可选的 MinerU 原始 docx。 */
    data class Bundle(
        val sourceName: String,
        val markdown: String,
        val images: List<File> = emptyList(),
        val docx: ByteArray? = null
    )

    data class SavedFile(val fileName: String, val path: String, val bytes: Int)

    data class Outcome(
        val files: List<SavedFile> = emptyList(),
        val failures: List<Pair<String, String>> = emptyList(),
        val notes: List<String> = emptyList(),
        val markdownCount: Int = 0,
        val docxCount: Int = 0,
        val imageCount: Int = 0
    ) {
        val isSuccess: Boolean get() = files.isNotEmpty()

        fun summary(): String {
            if (files.isEmpty()) return "没有文件写入"
            val parts = mutableListOf<String>()
            if (markdownCount > 0) parts += "$markdownCount 个 Markdown"
            if (docxCount > 0) parts += "$docxCount 个 Word"
            if (imageCount > 0) parts += "$imageCount 张图片"
            return if (parts.isEmpty()) "已写入 ${files.size} 个条目" else "已写入 " + parts.joinToString("、")
        }
    }

    private val ILLEGAL = Regex("[\\\\/:*?\"<>|\r\n\t]")
    private val CANONICAL_MARKER = Regex("""\[\[SHIROHA_IMAGE:(img_\d{4,})]]""")

    fun baseNameOf(sourceFileName: String): String {
        val withoutExt = sourceFileName.substringBeforeLast('.', sourceFileName)
        val clean = withoutExt.replace(ILLEGAL, "_").trim()
        return clean.take(48).ifBlank { "文档" }
    }

    fun timestamp(at: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(at))

    fun fileNameFor(sourceFileName: String, at: Long = System.currentTimeMillis()): String =
        "OCR_${baseNameOf(sourceFileName)}_${timestamp(at)}.md"

    fun mergedFileNameFor(at: Long = System.currentTimeMillis()): String =
        "OCR_批量合并_${timestamp(at)}.md"

    /** 逐文档导出：每个结果独立成一套 md/docx/图片目录，某个失败不影响其它文档。 */
    fun saveResults(
        context: Context,
        bundles: List<Bundle>,
        formats: Set<OcrExportFormat> = OcrExportFormat.entries.toSet(),
        at: Long = System.currentTimeMillis()
    ): Outcome = export(context, bundles, formats, merged = false, at = at)

    /** 合并导出：正文合成一份，图片各自带来源前缀放进同一个目录。 */
    fun saveMerged(
        context: Context,
        bundles: List<Bundle>,
        formats: Set<OcrExportFormat> = OcrExportFormat.entries.toSet(),
        at: Long = System.currentTimeMillis()
    ): Outcome = export(context, bundles, formats, merged = true, at = at)

    fun export(
        context: Context,
        bundles: List<Bundle>,
        formats: Set<OcrExportFormat>,
        merged: Boolean,
        at: Long = System.currentTimeMillis()
    ): Outcome {
        val usable = if (merged) {
            bundles.filter { it.markdown.trim().isNotEmpty() }
        } else {
            bundles
        }
        if (usable.isEmpty()) {
            return Outcome(failures = listOf("全部结果" to if (merged) "没有可保存的识别文本" else "识别文本为空"))
        }
        val fs = VaultWorkspace.workspaceFs(context)
            ?: return Outcome(
                failures = listOf("工作区" to "尚未设置工作区，请先在「我的 → 数据管理」里选择工作区文件夹。")
            ).also { AppLog.w("OCR", "保存识别结果失败：未设置工作区") }

        val active = formats.ifEmpty { OcrExportFormat.entries.toSet() }
        return if (merged) exportMerged(fs, usable, active, at) else exportEach(fs, usable, active, at)
    }

    // ------------------------------------------------------------------ 逐文档

    private fun exportEach(
        fs: WorkspaceFs,
        bundles: List<Bundle>,
        formats: Set<OcrExportFormat>,
        at: Long
    ): Outcome {
        var markdownCount = 0
        var docxCount = 0
        var imageCount = 0
        val saved = mutableListOf<SavedFile>()
        val failures = mutableListOf<Pair<String, String>>()
        val notes = mutableListOf<String>()

        bundles.forEach { bundle ->
            if (bundle.markdown.trim().isEmpty()) {
                failures += bundle.sourceName to "识别文本为空"
                return@forEach
            }
            val folder = uniqueName(fs, fileNameFor(bundle.sourceName, at).removeSuffix(".md"))
            val root = "${VaultWorkspace.OCR_DIR}/$folder"
            val imageFolder = "$root/image"
            val withImages = OcrExportFormat.IMAGES in formats
            val withMarkdown = OcrExportFormat.MARKDOWN in formats
            val withDocx = OcrExportFormat.DOCX in formats
            var written = false

            // 1) 图片先落盘：md 的相对路径引用必须指向真实存在的文件
            val refs = mutableMapOf<String, String>()
            if (withImages && bundle.images.isNotEmpty()) {
                var imagesWritten = 0
                bundle.images.forEach { image ->
                    val rel = "image/${image.name}"
                    val bytes = runCatching { image.readBytes() }.getOrNull()
                    if (bytes == null) {
                        failures += bundle.sourceName to "读取图片失败：${image.name}"
                        return@forEach
                    }
                    val ok = runCatching { fs.write("$imageFolder/${image.name}", bytes) }
                        .onFailure { AppLog.e("OCR", "写入图片失败 $rel", it) }
                        .getOrDefault(false)
                    if (ok) {
                        refs[image.nameWithoutExtension] = rel
                        imagesWritten++
                    } else {
                        failures += bundle.sourceName to "写入图片失败：${image.name}"
                    }
                }
                if (imagesWritten > 0) {
                    imageCount += imagesWritten
                    written = true
                }
            } else if (bundle.images.isNotEmpty()) {
                notes += "${bundle.sourceName}: 已关闭图片导出，Markdown 中的图片位置写成文字占位"
            }

            // 2) Markdown：占位符 → 同目录下的相对路径引用
            val body = markerToMarkdown(bundle.markdown, refs)
            if (withMarkdown) {
                val path = "$root/$folder.md"
                val bytes = body.toByteArray(Charsets.UTF_8)
                val ok = runCatching { fs.write(path, bytes) }
                    .onFailure { AppLog.e("OCR", "写入工作区失败 $path", it) }
                    .getOrDefault(false)
                if (ok) {
                    markdownCount++
                    saved += SavedFile("$folder.md", path, bytes.size)
                    written = true
                } else {
                    failures += bundle.sourceName to "写入导出目录失败"
                }
            }

            // 3) Word：优先用 MinerU 原始 docx；没有就本地生成（公式降级为纯文本）
            if (withDocx) {
                val docxBytes = bundle.docx ?: runCatching {
                    DocxWriter.build(body) { reference -> resolveLocalImage(bundle.images, reference) }
                }.onFailure { AppLog.e("OCR", "生成 docx 失败 ${bundle.sourceName}", it) }.getOrNull()
                if (docxBytes == null) {
                    failures += bundle.sourceName to "生成 Word 文档失败"
                } else {
                    val path = "$root/$folder.docx"
                    val ok = runCatching { fs.write(path, docxBytes) }
                        .onFailure { AppLog.e("OCR", "写入 docx 失败 $path", it) }
                        .getOrDefault(false)
                    if (ok) {
                        docxCount++
                        saved += SavedFile("$folder.docx", path, docxBytes.size)
                        written = true
                    } else {
                        failures += bundle.sourceName to "写入 Word 文档失败"
                    }
                }
            }

            if (written) AppLog.i("OCR", "导出 ${bundle.sourceName} → ${VaultWorkspace.OCR_DIR}/$folder")
        }

        notes.forEach { AppLog.i("OCR", "导出提示：$it") }
        return Outcome(saved, failures, notes, markdownCount, docxCount, imageCount)
    }

    // ------------------------------------------------------------------ 合并

    private fun exportMerged(
        fs: WorkspaceFs,
        bundles: List<Bundle>,
        formats: Set<OcrExportFormat>,
        at: Long
    ): Outcome {
        val folder = uniqueName(fs, mergedFileNameFor(at).removeSuffix(".md"))
        val root = "${VaultWorkspace.OCR_DIR}/$folder"
        val imageFolder = "$root/image"
        val withImages = OcrExportFormat.IMAGES in formats
        var imageCount = 0
        // key = "<来源前缀>:<markerId>"，因为不同文档的 marker 都叫 img_0001
        val refs = mutableMapOf<String, String>()
        val failures = mutableListOf<Pair<String, String>>()
        val saved = mutableListOf<SavedFile>()

        // 合并导出里不同文档的图片都叫 img_0001.png，落盘时必须加来源前缀
        val allImages = bundles.flatMap { bundle ->
            val prefix = baseNameOf(bundle.sourceName)
            bundle.images.map { image ->
                MergedImage("$prefix:${image.nameWithoutExtension}", "${prefix}_${image.name}", image)
            }
        }

        if (withImages) {
            allImages.forEach { image ->
                val bytes = runCatching { image.file.readBytes() }.getOrNull()
                if (bytes == null) {
                    failures += image.sourcePrefix() to "读取图片失败：${image.exportName}"
                    return@forEach
                }
                val ok = runCatching { fs.write("$imageFolder/${image.exportName}", bytes) }
                    .onFailure { AppLog.e("OCR", "写入图片失败 ${image.exportName}", it) }
                    .getOrDefault(false)
                if (ok) {
                    refs[image.key] = "image/${image.exportName}"
                    imageCount++
                } else {
                    failures += image.sourcePrefix() to "写入图片失败：${image.exportName}"
                }
            }
            if (imageCount > 0) saved += SavedFile("image", imageFolder, 0)
        }

        val mergedBody = bundles.joinToString("\n\n---\n\n") { bundle ->
            val prefix = baseNameOf(bundle.sourceName)
            "<!-- 来源：${bundle.sourceName} -->\n\n" + markerToMarkdown(bundle.markdown.trim(), refs, "$prefix:")
        }

        var markdownCount = 0
        var docxCount = 0
        if (OcrExportFormat.MARKDOWN in formats) {
            val path = "$root/$folder.md"
            val bytes = mergedBody.toByteArray(Charsets.UTF_8)
            val ok = runCatching { fs.write(path, bytes) }
                .onFailure { AppLog.e("OCR", "写入工作区失败 $path", it) }
                .getOrDefault(false)
            if (ok) {
                markdownCount++
                saved += SavedFile("$folder.md", path, bytes.size)
            } else {
                failures += "全部结果" to "写入导出目录失败"
            }
        }
        if (OcrExportFormat.DOCX in formats) {
            val resolver = DocxWriter.ImageResolver { reference -> resolveMergedImage(allImages, reference) }
            val docxBytes = runCatching { DocxWriter.build(mergedBody, resolver) }
                .onFailure { AppLog.e("OCR", "生成合并 docx 失败", it) }
                .getOrNull()
            if (docxBytes == null) {
                failures += "全部结果" to "生成 Word 文档失败"
            } else {
                val path = "$root/$folder.docx"
                val ok = runCatching { fs.write(path, docxBytes) }
                    .onFailure { AppLog.e("OCR", "写入 docx 失败 $path", it) }
                    .getOrDefault(false)
                if (ok) {
                    docxCount++
                    saved += SavedFile("$folder.docx", path, docxBytes.size)
                } else {
                    failures += "全部结果" to "写入 Word 文档失败"
                }
            }
        }
        return Outcome(saved, failures, emptyList(), markdownCount, docxCount, imageCount)
    }

    // ------------------------------------------------------------------ 工具

    /**
     * 同名目录避让。这里用 `exists` 而不是 `listFiles`：`listFiles` 会过滤子目录，
     * 拿不到「目录已存在」的信息，用文件存在性判断才能覆盖「只导图片」这类没有 md/docx 的场景。
     */
    private fun uniqueName(fs: WorkspaceFs, base: String): String {
        var candidate = base
        var counter = 2
        while (fs.exists("${VaultWorkspace.OCR_DIR}/$candidate")) {
            candidate = "${base}_$counter"
            counter++
        }
        return candidate
    }

    /**
     * 把 `[[SHIROHA_IMAGE:img_0001]]` 换成相对路径的 Markdown 图片引用。
     * 解析不到图片时降级为文字占位，避免留下死链。
     */
    private fun markerToMarkdown(
        markdown: String,
        refs: Map<String, String>,
        idPrefix: String = ""
    ): String {
        val canonical = QuestionImageMarker.canonicalize(markdown)
        return CANONICAL_MARKER.replace(canonical) { match ->
            val id = match.groupValues[1]
            val rel = refs["$idPrefix$id"]
            if (rel.isNullOrBlank()) "【图片未导出：$id】" else "![图片]($rel)"
        }
    }

    private fun resolveLocalImage(images: List<File>, reference: String): File? {
        val id = QuestionImageMarker.idsIn(reference).firstOrNull()
        if (id != null) return images.firstOrNull { it.nameWithoutExtension == id }
        val cleaned = reference.substringAfter("](", reference).trim()
        val fileName = cleaned.substringAfterLast('/')
        return images.firstOrNull { it.name == fileName }
    }

    private class MergedImage(val key: String, val exportName: String, val file: File) {
        fun sourcePrefix(): String = key.substringBefore(':')
    }

    private fun resolveMergedImage(images: List<MergedImage>, reference: String): File? {
        val cleaned = reference.substringAfter("](", reference).trim()
        val fileName = cleaned.substringAfterLast('/')
        images.firstOrNull { it.exportName == fileName }?.let { return it.file }
        // 兜底：按 marker id 找第一张同名图片
        val id = QuestionImageMarker.idsIn(reference).firstOrNull()
        return if (id != null) images.firstOrNull { it.key.substringAfter(':') == id }?.file else null
    }
}
