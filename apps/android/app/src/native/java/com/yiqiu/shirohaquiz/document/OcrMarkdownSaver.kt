package com.yiqiu.shirohaquiz.document

import android.content.Context
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 把识别结果落到工作区 `inbox/`（Round 12）。
 *
 * 为什么落盘而不是直接建题库：
 * 1. 用户可能只想留存文本、稍后再整理，MinerU 的 Markdown 里表格与公式结构不适合硬塞进题库解析器；
 * 2. 写进 `inbox/` 之后走既有 Inbox 静默导入链路，判重、改名、失败重试都是现成的；
 * 3. 题库写入必须经过用户确认，这是本轮硬约束。
 *
 * 文件名带秒级时间戳，同一批次内同名文件靠 `_2`、`_3` 后缀避让；
 * 已存在的同名文件不覆盖，宁可多出一个副本也不悄悄改用户的数据。
 */
object OcrMarkdownSaver {

    data class SavedFile(val fileName: String, val path: String, val bytes: Int)

    data class Outcome(
        val files: List<SavedFile> = emptyList(),
        val failures: List<Pair<String, String>> = emptyList()
    ) {
        val isSuccess: Boolean get() = files.isNotEmpty()
    }

    private val ILLEGAL = Regex("[\\\\/:*?\"<>|\\r\\n\\t]")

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

    /**
     * 逐文件保存。每个结果独立成文件，某个失败不影响其它文件落盘。
     */
    fun saveResults(
        context: Context,
        results: List<Pair<String, String>>,
        at: Long = System.currentTimeMillis()
    ): Outcome {
        if (results.isEmpty()) return Outcome()
        val fs = VaultWorkspace.workspaceFs(context)
            ?: return Outcome(failures = listOf("工作区" to "尚未设置工作区，请先在「我的 → 数据管理」里选择工作区文件夹。")).also {
                AppLog.w("OCR", "保存识别结果失败：未设置工作区")
            }
        val existing = fs.listFiles(VaultWorkspace.INBOX_DIR).map { it.name }
        val used = existing.toMutableSet()
        val saved = mutableListOf<SavedFile>()
        val failures = mutableListOf<Pair<String, String>>()

        results.forEachIndexed { index, (sourceName, markdown) ->
            val trimmed = markdown.trim()
            if (trimmed.isEmpty()) {
                failures += sourceName to "识别文本为空"
                return@forEachIndexed
            }
            val base = fileNameFor(sourceName, at).removeSuffix(".md")
            var candidate = "$base.md"
            var counter = 2
            while (candidate in used) {
                candidate = "${base}_$counter.md"
                counter++
            }
            val path = "${VaultWorkspace.INBOX_DIR}/$candidate"
            val ok = runCatching { fs.write(path, trimmed.toByteArray(Charsets.UTF_8)) }
                .onFailure { AppLog.e("OCR", "写入工作区失败 $path", it) }
                .getOrDefault(false)
            if (ok) {
                used += candidate
                saved += SavedFile(candidate, path, trimmed.toByteArray().size)
            } else {
                failures += sourceName to "写入工作区失败"
            }
        }
        return Outcome(files = saved, failures = failures)
    }

    /** 合并成一个文件；段落之间用分隔线与来源文件名隔开。 */
    fun saveMerged(
        context: Context,
        results: List<Pair<String, String>>,
        at: Long = System.currentTimeMillis()
    ): Outcome {
        val usable = results.filter { it.second.trim().isNotEmpty() }
        if (usable.isEmpty()) return Outcome(failures = listOf("全部结果" to "没有可保存的识别文本"))
        val fs = VaultWorkspace.workspaceFs(context)
            ?: return Outcome(failures = listOf("工作区" to "尚未设置工作区，请先在「我的 → 数据管理」里选择工作区文件夹。"))
        val existing = fs.listFiles(VaultWorkspace.INBOX_DIR).map { it.name }
        val base = mergedFileNameFor(at).removeSuffix(".md")
        var candidate = "$base.md"
        var counter = 2
        while (candidate in existing) {
            candidate = "${base}_$counter.md"
            counter++
        }
        val body = usable.joinToString("\n\n---\n\n") { (name, markdown) ->
            "<!-- 来源：$name -->\n\n${markdown.trim()}"
        }
        val path = "${VaultWorkspace.INBOX_DIR}/$candidate"
        val ok = runCatching { fs.write(path, body.toByteArray(Charsets.UTF_8)) }.getOrDefault(false)
        return if (ok) {
            Outcome(files = listOf(SavedFile(candidate, path, body.toByteArray().size)))
        } else {
            Outcome(failures = listOf("全部结果" to "写入工作区失败"))
        }
    }
}
