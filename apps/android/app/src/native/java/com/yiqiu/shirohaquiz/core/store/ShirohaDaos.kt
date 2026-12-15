package com.yiqiu.shirohaquiz.core.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface BankDao {
    @Query("SELECT * FROM banks ORDER BY name")
    fun all(): List<BankEntity>

    @Query("SELECT COUNT(*) FROM banks")
    fun count(): Int

    @Query("SELECT * FROM banks WHERE id = :id")
    fun byId(id: String): BankEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAll(items: List<BankEntity>)

    @Query("DELETE FROM banks WHERE id NOT IN (:keepIds)")
    fun deleteMissing(keepIds: List<String>)

    @Query("DELETE FROM banks")
    fun clear()
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders")
    fun all(): List<FolderEntity>

    @Query("SELECT COUNT(*) FROM folders")
    fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAll(items: List<FolderEntity>)

    @Query("DELETE FROM folders WHERE id NOT IN (:keepIds)")
    fun deleteMissing(keepIds: List<String>)

    @Query("DELETE FROM folders")
    fun clear()
}

@Dao
interface QuestionDao {
    @Query("SELECT COUNT(*) FROM questions")
    fun count(): Int

    @Query("SELECT * FROM questions WHERE bankId = :bankId ORDER BY number")
    fun byBank(bankId: String): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE questionId = :questionId")
    fun byQuestionId(questionId: String): List<QuestionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAll(items: List<QuestionEntity>)

    @Query("DELETE FROM questions WHERE bankId = :bankId AND questionId NOT IN (:keepIds)")
    fun deleteMissingInBank(bankId: String, keepIds: List<String>)

    @Query("DELETE FROM questions WHERE bankId NOT IN (:keepBankIds)")
    fun deleteBanks(keepBankIds: List<String>)

    @Query("DELETE FROM questions")
    fun clear()
}

@Dao
interface FsrsStateDao {
    @Query("SELECT COUNT(*) FROM fsrs_states")
    fun count(): Int

    @Query("SELECT * FROM fsrs_states")
    fun all(): List<FsrsStateEntity>

    @Query("SELECT * FROM fsrs_states WHERE cardKey = :cardKey")
    fun byKey(cardKey: String): FsrsStateEntity?

    @Query("SELECT COUNT(*) FROM fsrs_states WHERE dueAt <= :now")
    fun dueCount(now: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(item: FsrsStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAll(items: List<FsrsStateEntity>)

    @Query("DELETE FROM fsrs_states WHERE cardKey NOT IN (:keepKeys)")
    fun deleteMissing(keepKeys: List<String>)

    @Query("DELETE FROM fsrs_states")
    fun clear()
}

@Dao
interface ReviewLogDao {
    @Query("SELECT COUNT(*) FROM review_log")
    fun count(): Int

    @Query("SELECT * FROM review_log ORDER BY reviewTime DESC LIMIT :limit")
    fun latest(limit: Int): List<ReviewLogEntity>

    @Insert
    fun insert(item: ReviewLogEntity): Long

    /**
     * 插件上报真实耗时：只更新该题**最近一条**日志的 durationMs。
     *
     * review_log 设计为 append-only，唯一允许的原地更新就是补全耗时字段：
     * 交卷时先写一条 durationMs=0 的日志，插件随后上报真实值补上，不新增行。
     */
    @Query(
        "UPDATE review_log SET durationMs = :durationMs WHERE id = " +
            "(SELECT id FROM review_log WHERE questionId = :questionId ORDER BY reviewTime DESC, id DESC LIMIT 1)"
    )
    fun updateLatestDuration(questionId: String, durationMs: Long): Int

    @Query("DELETE FROM review_log")
    fun clear()
}

/**
 * 快照写入：一个事务内完成「upsert + 删除多余行」，
 * 保证 Room 里的结构与内存状态始终一致，不出现半截数据。
 */

/** 渲染结果缓存 DAO：只按哈希读写，容量由上层按 LRU 控制。 */
@Dao
interface RenderedHtmlDao {
    @Query("SELECT html FROM rendered_html WHERE textHash = :textHash LIMIT 1")
    fun html(textHash: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsert(entity: RenderedHtmlEntity)

    @Query("SELECT * FROM rendered_html ORDER BY updatedAt DESC LIMIT :limit")
    fun recent(limit: Int): List<RenderedHtmlEntity>

    @Query("SELECT COUNT(*) FROM rendered_html")
    fun count(): Int

    /** 当前缓存正文总字节数（Round 12 容量治理用）。 */
    @Query("SELECT COALESCE(SUM(LENGTH(html)), 0) FROM rendered_html")
    fun totalBytes(): Long

    /** 按 updatedAt 最老的先删，单次最多删 limit 条。 */
    @Query("DELETE FROM rendered_html WHERE textHash IN (SELECT textHash FROM rendered_html ORDER BY updatedAt ASC LIMIT :limit)")
    fun deleteOldest(limit: Int)

    @Query("DELETE FROM rendered_html")
    fun clear()

    @Query("DELETE FROM rendered_html WHERE textHash = :textHash")
    fun delete(textHash: String)

    @Query("DELETE FROM rendered_html WHERE textHash NOT IN (:keep)")
    fun deleteExcept(keep: List<String>)
}
