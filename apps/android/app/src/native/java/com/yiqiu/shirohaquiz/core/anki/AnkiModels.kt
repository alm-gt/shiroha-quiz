package com.yiqiu.shirohaquiz.core.anki

import com.yiqiu.shirohaquiz.importer.model.Question
import java.io.File

/**
 * Anki `.apkg` 互通的最小模型集（Round 12）。
 *
 * 刻意只覆盖「Basic 型笔记 + 单卡组」这一条最常见路径：把 Anki 的全部特性（多种模板、
 * 生成式填空、牌组选项组、复习进度）都映射过来，等于重写整个 Anki 调度器，收益远小于风险。
 * 不支持的部分一律在预览里如实告知，而不是悄悄丢数据。
 */
open class AnkiException(message: String) : Exception(message)

/** 结构上不兼容（例如 zstd 压缩的新版卡组），不是文件损坏。 */
class AnkiUnsupportedException(message: String) : AnkiException(message)

data class AnkiNoteDraft(
    val fields: List<String>,
    val tags: List<String> = emptyList(),
    val modelName: String = ""
)

data class AnkiDeckPreview(
    val deckName: String,
    val fieldNames: List<String>,
    val questions: List<Question>,
    val mediaNames: List<String>,
    val extractedMedia: Map<String, File> = emptyMap(),
    val skippedNotes: Int = 0,
    val notes: Int = 0
) {
    val questionCount: Int get() = questions.size
    val mediaCount: Int get() = mediaNames.size
}

data class AnkiExportResult(
    val file: File,
    val questionCount: Int,
    val mediaCount: Int
) {
    val sizeBytes: Long get() = file.length()
}
