package com.yiqiu.shirohaquiz.core.anki

import android.content.Context
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionImage
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.QuizRepository
import java.io.File

/**
 * Anki 笔记 → Shiroha Question（Round 12）。
 *
 * 字段映射只做一次约定，并写进文档：
 * - 第 1 个字段 → 题干；
 * - 第 2 个及之后的字段 → 解析（多个字段用分隔线连起来，避免信息丢失）；
 * - 第 2 个字段的纯文本（截断 200 字）→ 标准答案，题目类型记为 SHORT，便于「先自己答、再看解析」。
 *
 * 不写入题库的路径叫 [preview]；写库必须显式调用 [importIntoBank]，MCP 的 dryRun 也走它。
 */
object AnkiImporter {

    const val MAX_NOTE_TEXT = 8_000

    fun preview(context: Context, apkg: File, mediaDir: File): AnkiDeckPreview {
        require(apkg.isFile) { "找不到卡组文件：${apkg.name}" }
        val archive = ApkgArchive(apkg)
        try {
            archive.open()
            val media = AnkiMediaExtractor.extract(archive, mediaDir)
            val questions = archive.notes.mapNotNull { note ->
                toQuestion(note.fields, note.tags, media)
            }
            return AnkiDeckPreview(
                deckName = archive.deckName,
                fieldNames = archive.fieldNames,
                questions = questions,
                mediaNames = media.byName.keys.toList(),
                extractedMedia = media.byName,
                skippedNotes = archive.skippedNotes,
                notes = archive.notes.size
            )
        } finally {
            archive.close()
        }
    }

    /** 预览确认后真正落库；返回同一个 preview 便于界面复用统计。 */
    fun importIntoBank(
        context: Context,
        apkg: File,
        mediaDir: File,
        bankName: String? = null
    ): AnkiDeckPreview {
        val preview = preview(context, apkg, mediaDir)
        if (preview.questions.isEmpty()) throw AnkiException("卡组里没有可导入的题目。")
        QuizRepository.importBank(
            context,
            bankName?.trim()?.ifBlank { null } ?: preview.deckName,
            preview.questions
        )
        return preview
    }

    fun toQuestion(
        fields: List<String>,
        tags: List<String>,
        media: AnkiMediaExtractor.Result
    ): Question? {
        val safeFields = fields.map { it.take(MAX_NOTE_TEXT) }
        val front = AnkiHtml.toMarkdown(safeFields.firstOrNull().orEmpty()) { media.resolve(it)?.absolutePath }
        if (front.isBlank()) return null
        val rest = safeFields.drop(1)
        val analysis = rest.joinToString("\n\n---\n\n") { field ->
            AnkiHtml.toMarkdown(field) { media.resolve(it)?.absolutePath }
        }.trim()
        val plainBack = rest.firstOrNull()?.let(AnkiHtml::plainText).orEmpty().take(200)

        val images = Regex("!\\[[^\\]]*\\]\\(file://([^)]*)\\)")
            .findAll(front + "\n" + analysis)
            .mapNotNull { match ->
                val path = match.groupValues[1].replace("%20", " ")
                val file = File(path)
                if (!file.isFile) null else QuestionImage(
                    localPath = file.absolutePath,
                    sourceName = file.name,
                    order = 0,
                    sizeBytes = file.length()
                )
            }
            .distinctBy { it.localPath }
            .mapIndexed { index, image -> image.copy(order = index + 1) }
            .toList()

        return Question(
            type = QuestionType.SHORT,
            question = front,
            answer = listOfNotNull(plainBack.takeIf { it.isNotBlank() }),
            analysis = analysis,
            images = images,
            tags = tags,
            source = "Anki 导入"
        )
    }
}
