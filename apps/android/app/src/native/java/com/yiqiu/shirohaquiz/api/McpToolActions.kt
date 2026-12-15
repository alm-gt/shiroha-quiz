package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.anki.AnkiException
import com.yiqiu.shirohaquiz.core.anki.AnkiExporter
import com.yiqiu.shirohaquiz.core.anki.AnkiImporter
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.logging.LogLevel
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.text.MathDomCache
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.QuizBank
import com.yiqiu.shirohaquiz.state.QuizRepository
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.io.File
import java.util.Locale

/**
 * MCP 工具的业务实现（Round 11）。
 *
 * 设计约束：
 * 1. **复用**：读写都走 `QuizRepository` 的内存状态 + `replaceBankQuestions`，
 *    与 App 内编辑行为完全一致（错题本/收藏夹/FSRS/进度会一起被维护）。
 * 2. **防爆**：列表类一律分页 + 截断，单条字符串最长 [PREVIEW_CHARS]；
 *    搜索/批量各有硬上限，绝不允许一次把整库吐给 AI。
 * 3. **安全分级**：写/删必须 `confirm=true` 或 `dryRun=false` 才真正落库；
 *    批量更新默认 `dryRun=true`（只预览）。
 * 4. **可重试**：单个工具执行包在 [retryOnce] 里，IO 抖动重试一次。
 */
object McpToolActions {

    const val PREVIEW_CHARS = 80
    const val MAX_PAGE_SIZE = 100
    const val MAX_SEARCH_LIMIT = 100
    const val MAX_BATCH_UPDATE = 200
    const val MAX_BATCH_DELETE = 50
    const val MAX_FILE_READ_BYTES = 64 * 1024
    const val MAX_FILE_WRITE_BYTES = 256 * 1024
    const val MAX_APKG_BYTES = 200L * 1024 * 1024
    const val MAX_LOG_LINES = 500
    const val SNIPPET_RADIUS = 40

    // ------------------------------------------------------------------ 批次 1

    fun listQuestions(context: Context, args: JSONObject): JSONObject {
        val bank = resolveBank(args)
        val filter = args.optString("filter", "all").ifBlank { "all" }
        val page = args.optInt("page", 1).coerceAtLeast(1)
        val pageSize = args.optInt("pageSize", 20).coerceIn(1, MAX_PAGE_SIZE)

        val wrongIds = QuizRepository.wrongBook
            .filter { it.bankId == bank.id }
            .map { it.question.id }
            .toSet()
        val favoriteIds = QuizRepository.favoriteQuestions
            .filter { it.bankId == bank.id }
            .map { it.question.id }
            .toSet()

        val filtered = when (filter) {
            "wrong_book" -> bank.questions.filter { it.id in wrongIds }
            "favorite" -> bank.questions.filter { it.id in favoriteIds }
            "all" -> bank.questions
            else -> throw ApiException("invalid_filter", "filter 只能是 all / wrong_book / favorite")
        }

        val from = (page - 1) * pageSize
        val slice = if (from >= filtered.size) emptyList() else filtered.subList(
            from,
            minOf(from + pageSize, filtered.size)
        )
        val array = JSONArray()
        slice.forEach { question ->
            array.put(
                JSONObject()
                    .put("id", question.id)
                    .put("number", question.number)
                    .put("type", question.type.name)
                    .put("questionPreview", preview(question.question))
                    .put("isWrong", question.id in wrongIds)
                    .put("isFavorite", question.id in favoriteIds)
            )
        }
        return JSONObject()
            .put("bankId", bank.id)
            .put("bankName", bank.name)
            .put("filter", filter)
            .put("total", filtered.size)
            .put("page", page)
            .put("pageSize", pageSize)
            .put("hasMore", from + slice.size < filtered.size)
            .put("questions", array)
    }

    fun getQuestion(context: Context, args: JSONObject): JSONObject {
        val bank = resolveBank(args)
        val questionId = args.optString("questionId").trim()
        if (questionId.isBlank()) throw ApiException("missing_question_id")
        val question = bank.questions.firstOrNull { it.id == questionId }
            ?: throw ApiException("question_not_found", "题库「${bank.name}」里没有 id=$questionId")

        val wrong = QuizRepository.wrongBook.firstOrNull {
            it.bankId == bank.id && it.question.id == questionId
        }
        val favorite = QuizRepository.favoriteQuestions.firstOrNull {
            it.bankId == bank.id && it.question.id == questionId
        }
        val fsrs = QuizRepository.fsrsSnapshot(bank.id, questionId)

        val options = JSONArray()
        question.options.forEach { option ->
            options.put(JSONObject().put("key", option.key).put("text", option.text))
        }
        // 题干与解析原样返回（含 LaTeX 定界符），绝不返回渲染后的 HTML：
        // 外部 AI 需要的是可编辑的源码，HTML 只会污染回写的 patch。
        return JSONObject()
            .put("bankId", bank.id)
            .put("bankName", bank.name)
            .put("id", question.id)
            .put("number", question.number)
            .put("type", question.type.name)
            .put("question", question.question)
            .put("options", options)
            .put("answer", JSONArray(question.answer))
            .put("analysis", question.analysis)
            .put(
                "blankAnswers",
                JSONArray(question.blankAnswers.map { JSONArray(it) })
            )
            .put("images", question.images.size)
            .put("isWrong", wrong != null)
            .put("isFavorite", favorite != null)
            .put(
                "wrongRecord",
                if (wrong == null) JSONObject.NULL else JSONObject()
                    .put("wrongCount", wrong.wrongCount)
                    .put("rightCount", wrong.rightCount)
                    .put("status", wrong.status)
                    .put("lastAnswer", JSONArray(wrong.lastAnswer))
                    .put("lastWrongAt", wrong.lastWrongAt)
                    .put("lastReviewedAt", wrong.lastReviewedAt ?: JSONObject.NULL)
                    .put("nextReviewAt", wrong.nextReviewAt ?: JSONObject.NULL)
            )
            .put(
                "fsrs",
                JSONObject()
                    .put("stability", fsrs.stability ?: JSONObject.NULL)
                    .put("difficulty", fsrs.difficulty ?: JSONObject.NULL)
                    .put("dueAt", fsrs.dueAt)
                    .put("lastReviewAt", fsrs.lastReviewAt ?: JSONObject.NULL)
                    .put("reps", fsrs.reps)
                    .put("lapses", fsrs.lapses)
                    .put("isNew", fsrs.isNew)
            )
    }

    fun searchQuestions(context: Context, args: JSONObject): JSONObject {
        val keyword = args.optString("keyword").trim()
        if (keyword.isBlank()) throw ApiException("missing_keyword")
        val limit = args.optInt("limit", 20).coerceIn(1, MAX_SEARCH_LIMIT)
        val scopedBankId = args.optString("bankId").trim().takeIf { it.isNotBlank() }
        val banks = if (scopedBankId == null) {
            QuizRepository.banks.toList()
        } else {
            listOf(
                QuizRepository.banks.firstOrNull { it.id == scopedBankId }
                    ?: throw ApiException("bank_not_found", "没有 id=$scopedBankId 的题库")
            )
        }

        val matches = JSONArray()
        var truncated = false
        outer@ for (bank in banks) {
            for (question in bank.questions) {
                val hitInQuestion = question.question.indexOf(keyword, ignoreCase = true)
                val hitInAnalysis = question.analysis.indexOf(keyword, ignoreCase = true)
                if (hitInQuestion < 0 && hitInAnalysis < 0) continue
                if (matches.length() >= limit) {
                    truncated = true
                    break@outer
                }
                val source = if (hitInQuestion >= 0) question.question else question.analysis
                val index = if (hitInQuestion >= 0) hitInQuestion else hitInAnalysis
                matches.put(
                    JSONObject()
                        .put("bankId", bank.id)
                        .put("bankName", bank.name)
                        .put("questionId", question.id)
                        .put("number", question.number)
                        .put("field", if (hitInQuestion >= 0) "question" else "analysis")
                        .put("snippet", snippet(source, index, keyword.length))
                )
            }
        }
        return JSONObject()
            .put("keyword", keyword)
            .put("scope", scopedBankId ?: "all")
            .put("count", matches.length())
            .put("truncated", truncated)
            .put("matches", matches)
    }

    fun getStudyStats(context: Context, args: JSONObject): JSONObject {
        val period = args.optString("period", "week").ifBlank { "week" }.lowercase(Locale.ROOT)
        val now = System.currentTimeMillis()
        val startAt = when (period) {
            "today" -> startOfDay(now)
            "week" -> startOfDay(now) - 6L * DAY_MILLIS
            "month" -> startOfDay(now) - 29L * DAY_MILLIS
            "all" -> 0L
            else -> throw ApiException("invalid_period", "period 只能是 today / week / month / all")
        }

        val records = QuizRepository.studyRecords.filter { it.timestamp >= startAt }
        val answered = records.sumOf { it.total }
        val correct = records.sumOf { it.correct }
        val logs = RoomStore.reviewLogs(2_000).filter { it.reviewTime >= startAt }
        val averageDuration = when {
            logs.isNotEmpty() -> logs.sumOf { it.durationMs } / logs.size
            answered > 0 -> records.sumOf { (it.durationSeconds ?: 0) * 1000L } / answered
            else -> 0L
        }

        val byDay = records.groupBy { dayKey(it.timestamp) }.toSortedMap()
        val breakdown = JSONArray()
        byDay.forEach { (day, dayRecords) ->
            breakdown.put(
                JSONObject()
                    .put("date", day)
                    .put("sessions", dayRecords.size)
                    .put("answered", dayRecords.sumOf { it.total })
                    .put("correct", dayRecords.sumOf { it.correct })
            )
        }

        val totalQuestions = QuizRepository.banks.sumOf { it.questions.size }
        val wrongCount = QuizRepository.wrongBook.size
        val favoriteCount = QuizRepository.favoriteQuestions.size
        val correctRate = if (answered == 0) 0.0 else correct.toDouble() / answered

        return JSONObject()
            .put("period", period)
            .put("from", startAt)
            .put("to", now)
            .put("totalQuestions", totalQuestions)
            .put("answered", answered)
            .put("correctRate", (correctRate * 10_000).toInt() / 10_000.0)
            .put("wrongBookCount", wrongCount)
            .put("favoriteCount", favoriteCount)
            .put("sessions", records.size)
            .put("averageDurationMs", averageDuration)
            .put("dailyBreakdown", breakdown)
    }

    // ------------------------------------------------------------------ 批次 2

    fun updateQuestion(context: Context, args: JSONObject): JSONObject {
        val bank = resolveBank(args)
        val questionId = args.optString("questionId").trim()
        if (questionId.isBlank()) throw ApiException("missing_question_id")
        val patch = args.optJSONObject("patch") ?: throw ApiException("missing_patch")
        if (patch.length() == 0) throw ApiException("empty_patch")

        val questions = bank.questions.toMutableList()
        val index = questions.indexOfFirst { it.id == questionId }
        if (index < 0) throw ApiException("question_not_found")

        val current = questions[index]
        val updated = applyPatch(current, patch)
        // 只失效真正被改写的那一栏，避免顺手清掉另一栏仍在用的排版缓存
        val stemChanged = current.question != updated.question
        val analysisChanged = current.analysis != updated.analysis
        val textChanged = stemChanged || analysisChanged
        questions[index] = updated
        if (!QuizRepository.replaceBankQuestions(context, bank.id, questions)) {
            throw ApiException("update_failed")
        }
        if (stemChanged) MathDomCache.invalidate(context, current.question)
        if (analysisChanged) MathDomCache.invalidate(context, current.analysis)
        return JSONObject()
            .put("success", true)
            .put("bankId", bank.id)
            .put("questionId", questionId)
            .put("updatedFields", JSONArray(patch.keys().asSequence().toList()))
            .put("cacheInvalidated", textChanged)
    }

    fun addQuestion(context: Context, args: JSONObject): JSONObject {
        val bank = resolveBank(args)
        val payload = args.optJSONObject("question")
            ?: throw ApiException("missing_question", "question 必须是对象")
        val parsed = ShirohaApiActions.parseQuestions(JSONArray().put(payload))
        val question = parsed.firstOrNull() ?: throw ApiException("invalid_question", "题干为空")
        val questions = bank.questions + question
        if (!QuizRepository.replaceBankQuestions(context, bank.id, questions)) {
            throw ApiException("add_failed")
        }
        val saved = QuizRepository.banks.firstOrNull { it.id == bank.id }
            ?.questions?.lastOrNull { it.question == question.question }
        return JSONObject()
            .put("success", true)
            .put("bankId", bank.id)
            .put("questionId", saved?.id ?: question.id)
            .put("number", saved?.number ?: question.number)
            .put("total", QuizRepository.banks.firstOrNull { it.id == bank.id }?.questions?.size ?: 0)
    }

    fun deleteQuestion(context: Context, args: JSONObject): JSONObject {
        val bank = resolveBank(args)
        val questionId = args.optString("questionId").trim()
        if (questionId.isBlank()) throw ApiException("missing_question_id")
        if (!bank.questions.any { it.id == questionId }) throw ApiException("question_not_found")
        if (!args.optBoolean("confirm", false)) {
            return JSONObject()
                .put("needConfirm", true)
                .put("questionId", questionId)
                .put("hint", "这是破坏性操作。确认删除请再次调用并传 confirm=true；不可撤销。")
        }
        val target = bank.questions.first { it.id == questionId }
        if (!QuizRepository.deleteQuestion(context, bank.id, questionId)) {
            throw ApiException("delete_failed")
        }
        MathDomCache.invalidate(context, target.question)
        MathDomCache.invalidate(context, target.analysis)
        return JSONObject()
            .put("success", true)
            .put("questionId", questionId)
            .put("remainingCount", QuizRepository.banks.firstOrNull { it.id == bank.id }?.questions?.size ?: 0)
    }

    fun batchUpdateQuestions(context: Context, args: JSONObject): JSONObject {
        val bank = resolveBank(args)
        val updates = args.optJSONArray("updates") ?: throw ApiException("missing_updates")
        if (updates.length() == 0) throw ApiException("empty_updates")
        if (updates.length() > MAX_BATCH_UPDATE) {
            throw ApiException("too_many_updates", "单次最多 $MAX_BATCH_UPDATE 条，请分批")
        }
        val dryRun = args.optBoolean("dryRun", true)

        val questions = bank.questions.toMutableList()
        val preview = JSONArray()
        val missing = JSONArray()
        val textChangedTexts = mutableListOf<String>()
        var applied = 0

        for (i in 0 until updates.length()) {
            val item = updates.optJSONObject(i) ?: continue
            val questionId = item.optString("questionId").trim()
            val patch = item.optJSONObject("patch")
            if (questionId.isBlank() || patch == null || patch.length() == 0) {
                missing.put(questionId.ifBlank { "#$i" })
                continue
            }
            val index = questions.indexOfFirst { it.id == questionId }
            if (index < 0) {
                missing.put(questionId)
                continue
            }
            val current = questions[index]
            val updated = applyPatch(current, patch)
            if (dryRun) {
                preview.put(
                    JSONObject()
                        .put("questionId", questionId)
                        .put("number", current.number)
                        .put("fields", JSONArray(patch.keys().asSequence().toList()))
                        .put("before", preview(current.question))
                        .put("after", preview(updated.question))
                )
            } else {
                if (current.question != updated.question || current.analysis != updated.analysis) {
                    textChangedTexts += current.question
                    textChangedTexts += current.analysis
                }
                questions[index] = updated
                applied++
            }
        }

        if (dryRun) {
            return JSONObject()
                .put("dryRun", true)
                .put("willUpdate", preview.length())
                .put("missing", missing)
                .put("preview", preview)
                .put("hint", "确认无误后再调用一次，传 dryRun=false 才会真正写入。")
        }
        if (applied == 0) throw ApiException("nothing_to_apply", "没有可应用的更新")
        if (!QuizRepository.replaceBankQuestions(context, bank.id, questions)) {
            throw ApiException("batch_update_failed")
        }
        textChangedTexts.forEach { MathDomCache.invalidate(context, it) }
        return JSONObject()
            .put("dryRun", false)
            .put("applied", applied)
            .put("missing", missing)
            .put("cacheInvalidated", textChangedTexts.isNotEmpty())
    }

    fun batchDeleteQuestions(context: Context, args: JSONObject): JSONObject {
        val bank = resolveBank(args)
        val idsArray = args.optJSONArray("questionIds") ?: throw ApiException("missing_question_ids")
        val ids = (0 until idsArray.length()).map { idsArray.optString(it).trim() }
            .filter { it.isNotBlank() }
            .distinct()
        if (ids.isEmpty()) throw ApiException("empty_question_ids")
        if (ids.size > MAX_BATCH_DELETE) {
            throw ApiException("too_many_ids", "单次最多删 $MAX_BATCH_DELETE 道，请分批")
        }
        val existing = bank.questions.filter { it.id in ids }
        if (existing.isEmpty()) throw ApiException("question_not_found")
        if (!args.optBoolean("confirm", false)) {
            return JSONObject()
                .put("needConfirm", true)
                .put("willDelete", existing.size)
                .put("missing", JSONArray(ids.filterNot { id -> existing.any { it.id == id } }))
                .put("hint", "这是破坏性操作。确认删除请再次调用并传 confirm=true；不可撤销。")
        }
        val remaining = bank.questions.filterNot { it.id in ids }
        if (!QuizRepository.replaceBankQuestions(context, bank.id, remaining)) {
            throw ApiException("batch_delete_failed")
        }
        existing.forEach {
            MathDomCache.invalidate(context, it.question)
            MathDomCache.invalidate(context, it.analysis)
        }
        return JSONObject()
            .put("deletedCount", existing.size)
            .put("remainingCount", remaining.size)
    }

    // ------------------------------------------------------------------ 批次 3

    fun listWorkspaceFiles(context: Context, args: JSONObject): JSONObject {
        val dir = normalizeDir(args.optString("dir", "inbox"))
        val fs = VaultWorkspace.workspaceFs(context)
            ?: throw ApiException("no_workspace", "请先在 App 内设置工作区（我的 → 数据管理 → 设置工作区）")
        val array = JSONArray()
        fs.listFiles(dir).sortedBy { it.name }.forEach { entry ->
            array.put(
                JSONObject()
                    .put("name", entry.name)
                    .put("path", entry.path)
                    .put("size", entry.size)
                    .put("lastModified", entry.lastModified)
            )
        }
        return JSONObject().put("dir", dir).put("count", array.length()).put("files", array)
    }

    fun readWorkspaceFile(context: Context, args: JSONObject): JSONObject {
        val path = safeWorkspacePath(args.optString("path"))
        val fs = VaultWorkspace.workspaceFs(context) ?: throw ApiException("no_workspace")
        val bytes = fs.read(path) ?: throw ApiException("file_not_found", "读不到 $path")
        val truncated = bytes.size > MAX_FILE_READ_BYTES
        val slice = if (truncated) trimToUtf8Boundary(bytes, MAX_FILE_READ_BYTES) else bytes
        return JSONObject()
            .put("path", path)
            .put("size", bytes.size)
            .put("truncated", truncated)
            .put("content", String(slice, Charsets.UTF_8))
            .apply {
                if (truncated) {
                    put("hint", "文件超过 ${MAX_FILE_READ_BYTES / 1024} KB，只返回了前 ${MAX_FILE_READ_BYTES / 1024} KB")
                }
            }
    }

    /** 按字节上限截断，并回退到完整 UTF-8 字符边界，避免切出半个汉字。 */
    private fun trimToUtf8Boundary(bytes: ByteArray, limit: Int): ByteArray {
        var end = limit.coerceAtMost(bytes.size)
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
        return bytes.copyOfRange(0, end)
    }

    fun writeWorkspaceFile(context: Context, args: JSONObject): JSONObject {
        val path = safeWorkspacePath(args.optString("path"))
        val content = args.optString("content")
        if (content.isBlank()) throw ApiException("empty_content")
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_FILE_WRITE_BYTES) throw ApiException("content_too_large")
        validateExtension(path)
        if (!args.optBoolean("confirm", false)) {
            return JSONObject()
                .put("needConfirm", true)
                .put("path", path)
                .put("bytes", bytes.size)
                .put("hint", "确认写入请再次调用并传 confirm=true。若同名文件存在将被覆盖。")
        }
        val fs = VaultWorkspace.workspaceFs(context) ?: throw ApiException("no_workspace")
        if (!fs.write(path, bytes)) throw ApiException("write_failed", "写入 $path 失败")
        return JSONObject().put("success", true).put("path", path).put("bytes", bytes.size)
    }

    // ------------------------------------------------------------------ 日志

    /**
     * 读本地运行日志。返回**已脱敏的原始行**（含堆栈续行），让模型自己看上下文，
     * 不再做二次摘要——摘要会丢掉真正定位问题的那一行。
     */
    fun getAppLogs(context: Context, args: JSONObject): JSONObject {
        val levelRaw = args.optString("level", "ALL")
        val limit = args.optInt("limit", 100).coerceIn(1, MAX_LOG_LINES)
        val keyword = args.optString("keyword").trim().takeIf { it.isNotEmpty() }
        val level = LogLevel.parse(levelRaw)
        if (levelRaw.isNotBlank() && !levelRaw.equals("ALL", true) && level == null) {
            throw ApiException("invalid_level", "level 只支持 ALL / ERROR / WARN / INFO")
        }
        val entries = AppLog.entries(context, level, keyword, limit)
        val lines = JSONArray()
        entries.forEach { lines.put(it.raw) }
        return JSONObject()
            .put("level", levelRaw.uppercase(java.util.Locale.US))
            .put("keyword", keyword ?: JSONObject.NULL)
            .put("limit", limit)
            .put("count", lines.length())
            .put("lines", lines)
            .put("hint", if (lines.length() == 0) "没有匹配的日志；可能日志已清空或时间范围外。" else "日志已脱敏，可直接引用。")
    }

    // ------------------------------------------------------------------ Anki

    /** 导入 `.apkg`：默认只预览（dryRun=true），确认后才落库。 */
    fun importAnkiDeck(context: Context, args: JSONObject): JSONObject {
        val path = safeWorkspacePath(args.optString("path"))
        if (!path.lowercase(Locale.ROOT).endsWith(".apkg")) {
            throw ApiException("invalid_extension", "只支持 .apkg 卡组文件")
        }
        val fs = VaultWorkspace.workspaceFs(context)
            ?: throw ApiException("no_workspace", "请先在 App 内设置工作区，并把 .apkg 放进 inbox")
        val bytes = fs.read(path) ?: throw ApiException("file_not_found", "读不到 $path")
        if (bytes.isEmpty()) throw ApiException("empty_file", "$path 是空文件")
        if (bytes.size.toLong() > MAX_APKG_BYTES) {
            throw ApiException("file_too_large", "卡组超过 ${MAX_APKG_BYTES / (1024 * 1024)} MB")
        }
        val temp = File(context.cacheDir, "mcp-anki").apply { mkdirs() }.resolve("upload.apkg")
        val mediaDir = File(context.filesDir, "anki_media").apply { mkdirs() }
        try {
            temp.writeBytes(bytes)
            val dryRun = args.optBoolean("dryRun", true)
            val result = try {
                if (dryRun) {
                    AnkiImporter.preview(context, temp, mediaDir)
                } else {
                    AnkiImporter.importIntoBank(context, temp, mediaDir)
                }
            } catch (error: AnkiException) {
                throw ApiException("apkg_invalid", error.message ?: "卡组解析失败")
            } catch (error: IllegalArgumentException) {
                throw ApiException("apkg_invalid", error.message ?: "卡组解析失败")
            }
            val reply = JSONObject()
                .put("deckName", result.deckName)
                .put("questionCount", result.questionCount)
                .put("mediaCount", result.mediaCount)
                .put("skippedNotes", result.skippedNotes)
                .put("fields", JSONArray(result.fieldNames))
                .put("dryRun", dryRun)
                .put("path", path)
            if (dryRun) {
                reply.put("success", false)
                    .put("hint", "确认导入请再次调用并传 dryRun=false")
            } else {
                reply.put("success", true).put("imported", result.questionCount)
            }
            return reply
        } finally {
            temp.delete()
        }
    }

    /** 导出某个题库为 `.apkg`；有工作区就写进 inbox，否则落到应用私有目录。 */
    fun exportAnkiDeck(context: Context, args: JSONObject): JSONObject {
        val bank = resolveBank(args)
        if (bank.questions.isEmpty()) throw ApiException("empty_bank", "题库「${bank.name}」是空的，没什么可导出")
        val includeMedia = args.optBoolean("includeMedia", true)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "Anki_${sanitizeName(bank.name)}_$stamp.apkg"
        val temp = File(context.cacheDir, "mcp-anki").apply { mkdirs() }.resolve(fileName)
        try {
            val result = AnkiExporter.export(bank, temp, deckName = bank.name, includeMedia = includeMedia)
            val fs = VaultWorkspace.workspaceFs(context)
            val reply = JSONObject()
                .put("success", true)
                .put("deckName", bank.name)
                .put("questionCount", result.questionCount)
                .put("mediaCount", result.mediaCount)
                .put("includeMedia", includeMedia)
            if (fs != null) {
                val path = "${VaultWorkspace.INBOX_DIR}/$fileName"
                if (!fs.write(path, temp.readBytes())) throw ApiException("write_failed", "写入 $path 失败")
                reply.put("filePath", path)
                    .put("sizeBytes", temp.length())
                    .put("hint", "已保存到工作区 inbox，可用 Anki 桌面版导入")
            } else {
                val fallback = File(context.filesDir, "anki_export").apply { mkdirs() }.resolve(fileName)
                temp.copyTo(fallback, overwrite = true)
                reply.put("filePath", fallback.absolutePath)
                    .put("sizeBytes", fallback.length())
                    .put("hint", "尚未设置工作区，卡组已保存到应用私有目录")
            }
            return reply
        } finally {
            temp.delete()
        }
    }

    private fun sanitizeName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(32).ifBlank { "quiz" }

    // ------------------------------------------------------------------ 内部

    /** 解析一次业务调用；遇到瞬时 IO 异常重试一次。 */
    fun <T> retryOnce(block: () -> T): T {
        return try {
            block()
        } catch (error: java.io.IOException) {
            android.util.Log.w("ShirohaMcp", "tool IO failed, retrying once: ${error.message}")
            try {
                Thread.sleep(100)
            } catch (ignored: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            block()
        }
    }

    private fun resolveBank(args: JSONObject): QuizBank {
        val explicit = args.optString("bankId").trim()
        if (explicit.isNotBlank()) {
            return QuizRepository.banks.firstOrNull { it.id == explicit }
                ?: throw ApiException("bank_not_found", "没有 id=$explicit 的题库")
        }
        return QuizRepository.activeBank()
            ?: throw ApiException("no_bank", "当前没有任何题库，请先导入")
    }

    private fun applyPatch(current: Question, patch: JSONObject): Question {
        var question = current
        if (patch.has("question")) {
            val text = patch.optString("question").trim()
            if (text.isBlank()) throw ApiException("empty_question", "question 不能为空")
            question = question.copy(question = text)
        }
        if (patch.has("analysis")) {
            question = question.copy(analysis = patch.optString("analysis"))
        }
        if (patch.has("options")) {
            val array = patch.optJSONArray("options") ?: JSONArray()
            val options = mutableListOf<Option>()
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i)
                if (item != null) {
                    options += Option(
                        item.optString("key").ifBlank { ('A' + i).toString() },
                        item.optString("text")
                    )
                } else {
                    val text = array.optString(i)
                    if (text.isNotBlank()) options += Option(('A' + i).toString(), text)
                }
            }
            question = question.copy(options = options)
        }
        if (patch.has("answer")) {
            val answers = mutableListOf<String>()
            val array = patch.optJSONArray("answer")
            if (array != null) {
                for (i in 0 until array.length()) {
                    array.optString(i).takeIf { it.isNotBlank() }?.let(answers::add)
                }
            } else {
                patch.optString("answer").takeIf { it.isNotBlank() }?.let(answers::add)
            }
            if (answers.isEmpty()) throw ApiException("empty_answer", "answer 不能为空")
            question = question.copy(answer = answers)
        }
        return question.copy(version = current.version + 1)
    }

    private fun preview(text: String): String {
        val flat = text.replace(Regex("\\s+"), " ").trim()
        return if (flat.length <= PREVIEW_CHARS) flat else flat.take(PREVIEW_CHARS) + "…"
    }

    private fun snippet(source: String, index: Int, keywordLength: Int): String {
        val flat = source.replace(Regex("\\s+"), " ")
        // 把 index 映射到压缩空白后的字符串上，避免前导换行把窗口推歪
        val flatIndex = runCatching {
            source.substring(0, index).replace(Regex("\\s+"), " ").length
        }.getOrDefault(index).coerceIn(0, flat.length)
        val start = (flatIndex - SNIPPET_RADIUS).coerceAtLeast(0)
        val end = (flatIndex + keywordLength + SNIPPET_RADIUS).coerceAtMost(flat.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < flat.length) "…" else ""
        return prefix + flat.substring(start, end) + suffix
    }

    private fun normalizeDir(raw: String): String {
        val dir = raw.trim().trim('/').ifBlank { "inbox" }
        if (dir !in ALLOWED_DIRS) {
            throw ApiException("invalid_dir", "只支持 ${ALLOWED_DIRS.joinToString(" / ")}")
        }
        return dir
    }

    private fun safeWorkspacePath(raw: String): String {
        val path = raw.trim().trimStart('/')
        if (path.isBlank()) throw ApiException("missing_path")
        if (path.contains("..") || path.contains('\\')) {
            throw ApiException("invalid_path", "禁止路径穿越")
        }
        val dir = path.substringBefore('/')
        if (dir !in ALLOWED_DIRS || !path.contains('/')) {
            throw ApiException("invalid_path", "只允许 ${ALLOWED_DIRS.joinToString(" / ")} 下的文件")
        }
        return path
    }

    private fun validateExtension(path: String) {
        val dir = path.substringBefore('/')
        val name = path.substringAfterLast('/').lowercase(Locale.ROOT)
        val allowed = when (dir) {
            "plugins" -> listOf(".js", ".css")
            else -> listOf(".md", ".txt", ".json", ".csv")
        }
        if (allowed.none { name.endsWith(it) }) {
            throw ApiException("invalid_extension", "$dir 下只允许 ${allowed.joinToString(" / ")}")
        }
    }

    private fun startOfDay(timestamp: Long): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = timestamp
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    private fun dayKey(timestamp: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestamp))

    private val ALLOWED_DIRS = listOf("inbox", "plugins")
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000
}