package com.yiqiu.shirohaquiz.core.store

import android.content.Context
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.scheduler.FsrsCardState
import com.yiqiu.shirohaquiz.state.QuizBank
import com.yiqiu.shirohaquiz.state.QuizFolder
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Room 数据层入口。
 *
 * 职责划分：
 * - 题库 / 文件夹 / 题目 / FSRS 状态：**镜像**写入。SharedPreferences 仍是启动时的读取源，
 *   每次 `persist()` 之后把同一份内存状态写成结构化行，供后续查询与统计使用。
 * - 复习日志：**唯一存储**在 Room，append-only。
 *
 * 所有写操作都走单线程队列，永不阻塞 UI；写失败只记 [lastError]，不影响主流程。
 */
object RoomStore {

    private const val TABLE_CHUNK = 200

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "shiroha-room").apply { isDaemon = true }
    }

    @Volatile
    private var database: ShirohaDatabase? = null

    @Volatile
    private var pendingSnapshot: Snapshot? = null

    private val draining = AtomicBoolean(false)

    /** 最近一次写库失败原因，供数据管理页展示自检结论。 */
    @Volatile
    var lastError: String? = null
        private set

    /** 最近一次成功写库的统计。 */
    @Volatile
    var lastCounts: StoreCounts = StoreCounts()
        private set

    @Volatile
    var lastWriteAt: Long = 0L
        private set

    data class Snapshot(
        val banks: List<QuizBank>,
        val folders: List<QuizFolder>,
        val fsrsStates: Map<String, FsrsCardState>,
        val capturedAt: Long = System.currentTimeMillis()
    )

    fun init(context: Context): Boolean {
        if (database != null) return true
        return runCatching {
            synchronized(this) {
                if (database == null) {
                    database = ShirohaDatabase.build(context)
                }
            }
            true
        }.onFailure { lastError = "初始化 Room 失败：${it.message}" }
            .getOrDefault(false)
    }

    /** 测试用：注入内存数据库或关闭镜像。 */
    internal fun install(database: ShirohaDatabase?) {
        this.database = database
    }

    fun isReady(): Boolean = database != null

    // ---------------------------------------------------------------- 镜像写入

    /** 异步镜像：多次调用会合并成一次最新快照写入。 */
    fun mirrorAsync(banks: List<QuizBank>, folders: List<QuizFolder>, fsrsStates: Map<String, FsrsCardState>) {
        if (database == null) return
        pendingSnapshot = Snapshot(banks, folders, fsrsStates)
        if (!draining.compareAndSet(false, true)) return
        executor.execute { drain() }
    }

    private fun drain() {
        try {
            while (true) {
                val snapshot = pendingSnapshot ?: break
                pendingSnapshot = null
                writeSnapshot(snapshot)
            }
        } finally {
            draining.set(false)
            // 收尾阶段若又来了新快照，重新排一次，避免最后一次写被吞掉
            if (pendingSnapshot != null && draining.compareAndSet(false, true)) {
                executor.execute { drain() }
            }
        }
    }

    /** 同步镜像，供启动迁移与单元测试使用。 */
    fun mirrorBlocking(banks: List<QuizBank>, folders: List<QuizFolder>, fsrsStates: Map<String, FsrsCardState>): Boolean =
        writeSnapshot(Snapshot(banks, folders, fsrsStates))

    /**
     * 一次性迁移：在 Room 线程上写完整快照，完成后回调。
     * 主线程只负责发起，不等待，因此大题库也不会 ANR。
     */
    fun migrateAsync(
        banks: List<QuizBank>,
        folders: List<QuizFolder>,
        fsrsStates: Map<String, FsrsCardState>,
        onDone: (Boolean) -> Unit
    ) {
        if (database == null) {
            onDone(false)
            return
        }
        val snapshot = Snapshot(banks, folders, fsrsStates)
        executor.execute { onDone(writeSnapshot(snapshot)) }
    }

    /** 等待队列排空（单测用），返回是否在超时前排空。 */
    fun awaitIdle(timeoutMs: Long = 5_000L): Boolean {
        val latch = java.util.concurrent.CountDownLatch(1)
        executor.execute { latch.countDown() }
        return runCatching { latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrDefault(false)
    }

    private fun writeSnapshot(snapshot: Snapshot): Boolean {
        val db = database ?: return false
        return runCatching {
            val entries = snapshot.toEntities()
            // 四张表必须在同一事务里翻新，避免中途失败留下半套数据
            db.runInTransaction {
                val bankIds = entries.banks.map { it.id }
                if (bankIds.isEmpty()) {
                    db.bankDao().clear()
                    db.questionDao().clear()
                } else {
                    db.bankDao().upsertAll(entries.banks)
                    db.bankDao().deleteMissing(bankIds)
                    // 题库的题目是全量覆盖，先按 bank 清再写
                    db.questionDao().deleteBanks(bankIds)
                    entries.questions.chunked(200).forEach { db.questionDao().upsertAll(it) }
                }

                val folderIds = entries.folders.map { it.id }
                if (folderIds.isEmpty()) {
                    db.folderDao().clear()
                } else {
                    db.folderDao().upsertAll(entries.folders)
                    db.folderDao().deleteMissing(folderIds)
                }

                val keys = entries.fsrsStates.map { it.cardKey }
                if (keys.isEmpty()) {
                    db.fsrsStateDao().clear()
                } else {
                    entries.fsrsStates.chunked(200).forEach { db.fsrsStateDao().upsertAll(it) }
                    db.fsrsStateDao().deleteMissing(keys)
                }
            }
            lastCounts = StoreCounts(
                banks = entries.banks.size,
                folders = entries.folders.size,
                questions = entries.questions.size,
                fsrsStates = entries.fsrsStates.size,
                reviewLogs = lastCounts.reviewLogs
            )
            lastWriteAt = System.currentTimeMillis()
            lastError = null
            true
        }.onFailure { lastError = "写入 Room 失败：${it.message}" }
            .getOrDefault(false)
    }

    // ---------------------------------------------------------------- 复习日志

    fun appendReviewLog(
        bankId: String,
        questionId: String,
        rating: Int,
        reviewTime: Long,
        durationMs: Long,
        intervalDays: Double,
        stabilityBefore: Double?,
        stabilityAfter: Double?
    ) {
        val db = database ?: return
        executor.execute {
            runCatching {
                db.reviewLogDao().insert(
                    ReviewLogEntity(
                        bankId = bankId,
                        questionId = questionId,
                        rating = rating,
                        reviewTime = reviewTime,
                        durationMs = durationMs,
                        intervalDays = intervalDays,
                        stabilityBefore = stabilityBefore,
                        stabilityAfter = stabilityAfter
                    )
                )
                lastCounts = lastCounts.copy(reviewLogs = lastCounts.reviewLogs + 1)
            }.onFailure { lastError = "写入复习日志失败：${it.message}" }
        }
    }

    /** 同步插入，测试与「立即需要新计数」的场景使用。 */
    fun appendReviewLogBlocking(
        bankId: String,
        questionId: String,
        rating: Int,
        reviewTime: Long,
        durationMs: Long,
        intervalDays: Double,
        stabilityBefore: Double?,
        stabilityAfter: Double?
    ): Boolean {
        val db = database ?: return false
        return runCatching {
            db.reviewLogDao().insert(
                ReviewLogEntity(
                    bankId = bankId,
                    questionId = questionId,
                    rating = rating,
                    reviewTime = reviewTime,
                    durationMs = durationMs,
                    intervalDays = intervalDays,
                    stabilityBefore = stabilityBefore,
                    stabilityAfter = stabilityAfter
                )
            )
            true
        }.onFailure { lastError = "写入复习日志失败：${it.message}" }
            .getOrDefault(false)
    }

    /** 插件上报真实耗时（同步版，供 WebView 桥接线程调用）。 */
    fun updateLatestReviewDurationBlocking(questionId: String, durationMs: Long): Boolean {
        val db = database ?: return false
        return runCatching {
            db.reviewLogDao().updateLatestDuration(questionId, durationMs) > 0
        }.onFailure { lastError = "更新单题耗时失败：${it.message}" }.getOrDefault(false)
    }

    // ---------------------------------------------------------------- DOM 渲染缓存（Round 9）

    /** 按文本哈希读渲染结果；没有就返回 null（调用方回退到正常 KaTeX 渲染）。 */
    fun renderedHtml(textHash: String): String? = runCatching {
        database?.renderedHtmlDao()?.html(textHash)
    }.getOrNull()

    /** 一次取回最近的 N 条，用于冷启动时把缓存灌进内存。 */
    fun recentRenderedHtml(limit: Int): List<RenderedHtmlEntity> = runCatching {
        database?.renderedHtmlDao()?.recent(limit).orEmpty()
    }.getOrDefault(emptyList())

    fun renderedHtmlCount(): Int = runCatching {
        database?.renderedHtmlDao()?.count() ?: 0
    }.getOrDefault(0)

    /** 异步写入；缓存写失败不影响渲染，只记 lastError。写完之后顺手做一次容量检查。 */
    fun saveRenderedHtml(textHash: String, html: String, updatedAt: Long = System.currentTimeMillis()) {
        val db = database ?: return
        executor.execute {
            runCatching {
                db.renderedHtmlDao().upsert(RenderedHtmlEntity(textHash, html, updatedAt))
                trimRenderedHtml(db)
            }.onFailure { lastError = "写入渲染缓存失败：${it.message}" }
        }
    }

    /**
     * 渲染缓存的容量上限（Round 12）。
     *
     * 之前的策略只有「内存 300 条」，Room 一层没有任何上限：长期使用后表会无限长，
     * 冷启动 warm() 把它读回来也只会挤掉内存。现在两条线先到先触发：
     * 条目数超过 [MAX_RENDERED_HTML_ENTRIES]，或正文总字节超过 [MAX_RENDERED_HTML_BYTES]。
     * 淘汰按 updatedAt 升序删最老的——渲染缓存的价值本来就是「最近看过的题更快」。
     */
    fun enforceRenderedHtmlLimit() {
        val db = database ?: return
        executor.execute {
            runCatching { trimRenderedHtml(db) }
                .onFailure { AppLog.w("Room", "渲染缓存淘汰失败", it) }
        }
    }

    private fun trimRenderedHtml(db: ShirohaDatabase) {
        val dao = db.renderedHtmlDao()
        var count = dao.count()
        if (count > MAX_RENDERED_HTML_ENTRIES) {
            dao.deleteOldest(count - MAX_RENDERED_HTML_ENTRIES)
            count = dao.count()
        }
        var bytes = dao.totalBytes()
        if (bytes > MAX_RENDERED_HTML_BYTES) {
            // 逐批淘汰：每次删掉最老的 10%，避免一条大正文引发出几千次单删。
            while (bytes > MAX_RENDERED_HTML_BYTES && count > 0) {
                val batch = (count / 10).coerceAtLeast(1)
                dao.deleteOldest(batch)
                count = dao.count()
                bytes = dao.totalBytes()
            }
        }
    }

    const val MAX_RENDERED_HTML_ENTRIES = 2000
    const val MAX_RENDERED_HTML_BYTES = 5L * 1024L * 1024L

    /** 只保留给定的 key（LRU 淘汰用），其余删掉。 */
    fun retainRenderedHtml(keep: List<String>) {
        val db = database ?: return
        executor.execute {
            runCatching {
                if (keep.isEmpty()) db.renderedHtmlDao().clear()
                else db.renderedHtmlDao().deleteExcept(keep)
            }
        }
    }

    /** 删单条：题目文本被改写后，旧文本的排版结果已经没用了。 */
    fun deleteRenderedHtml(textHash: String) {
        val db = database ?: return
        executor.execute { runCatching { db.renderedHtmlDao().delete(textHash) } }
    }

    fun clearRenderedHtml() {
        val db = database ?: return
        executor.execute { runCatching { db.renderedHtmlDao().clear() } }
    }

    fun reviewLogCount(): Int = runCatching {
        database?.reviewLogDao()?.count() ?: 0
    }.getOrDefault(0)

    fun reviewLogs(limit: Int = 100): List<ReviewLogEntity> = runCatching {
        database?.reviewLogDao()?.latest(limit).orEmpty()
    }.getOrDefault(emptyList())

    // ---------------------------------------------------------------- 统计与清理

    fun counts(): StoreCounts = runCatching {
        val db = database ?: return StoreCounts()
        StoreCounts(
            banks = db.bankDao().count(),
            folders = db.folderDao().count(),
            questions = db.questionDao().count(),
            fsrsStates = db.fsrsStateDao().count(),
            reviewLogs = db.reviewLogDao().count()
        )
    }.getOrDefault(StoreCounts())

    /** 主线程安全的清空：把删表动作丢到 Room 单线程池里排队执行。 */
    fun clearAsync() {
        if (database == null) return
        executor.execute { clearBlocking() }
    }

    fun clearBlocking() {
        val db = database ?: return
        runCatching {
            db.bankDao().clear()
            db.folderDao().clear()
            db.questionDao().clear()
            db.fsrsStateDao().clear()
            db.reviewLogDao().clear()
            lastCounts = StoreCounts()
        }.onFailure {
            lastError = "清空 Room 失败：${it.message}"
            AppLog.e("Room", "清空本地数据失败", it)
        }
    }

    fun flushBlocking(timeoutMs: Long = 2_000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while ((draining.get() || pendingSnapshot != null) && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        return !draining.get() && pendingSnapshot == null
    }

    // ---------------------------------------------------------------- 映射

    private class Entities(
        val banks: List<BankEntity>,
        val folders: List<FolderEntity>,
        val questions: List<QuestionEntity>,
        val fsrsStates: List<FsrsStateEntity>
    )

    private fun Snapshot.toEntities(): Entities {
        val now = capturedAt
        val bankEntities = banks.map { bank ->
            BankEntity(
                id = bank.id,
                name = bank.name,
                groupName = bank.groupName,
                folderId = bank.folderId,
                questionCount = bank.questions.size,
                chapterCount = bank.chapters.size,
                updatedAt = now
            )
        }
        val folderEntities = folders.mapIndexed { index, folder ->
            FolderEntity(
                id = folder.id,
                name = folder.name,
                parentId = folder.parentId,
                sortIndex = index
            )
        }
        val questionEntities = ArrayList<QuestionEntity>()
        banks.forEach { bank ->
            bank.questions.forEach { question ->
                questionEntities += QuestionEntity(
                    bankId = bank.id,
                    questionId = question.id,
                    number = question.number,
                    type = question.type.name,
                    question = question.question,
                    optionsJson = question.options.joinToString(",") { option ->
                        JSONObject().put("key", option.key).put("text", option.text).toString()
                    }.let { if (it.isEmpty()) "[]" else "[$it]" },
                    answerJson = JSONArray(question.answer).toString(),
                    blankAnswersJson = JSONArray(question.blankAnswers.map { row -> JSONArray(row) }).toString(),
                    clozeItemsJson = JSONArray(
                        question.clozeItems.map { item ->
                            JSONObject()
                                .put("number", item.number)
                                .put("options", JSONArray(item.options.map { option ->
                                    JSONObject().put("key", option.key).put("text", option.text)
                                }))
                                .put("answer", item.answer)
                                .put("analysis", item.analysis)
                        }
                    ).toString(),
                    analysis = question.analysis,
                    chapterId = question.chapterId,
                    importChapterTitle = question.importChapterTitle,
                    updatedAt = now
                )
            }
        }
        val fsrsEntities = fsrsStates.map { (cardKey, state) ->
            val separator = cardKey.indexOf("::")
            val bankId = if (separator > 0) cardKey.substring(0, separator) else ""
            val questionId = if (separator > 0) cardKey.substring(separator + 2) else cardKey
            FsrsStateEntity(
                cardKey = cardKey,
                bankId = bankId,
                questionId = questionId,
                stability = state.stability,
                difficulty = state.difficulty,
                dueAt = state.dueAt,
                lastReviewAt = state.lastReviewAt,
                reps = state.reps,
                lapses = state.lapses
            )
        }
        return Entities(bankEntities, folderEntities, questionEntities, fsrsEntities)
    }
}