package com.yiqiu.shirohaquiz.core.store

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room 侧的题库表。
 *
 * 只存索引需要的信息（名称、所属文件夹、题量），题目正文在 [QuestionEntity]，
 * 避免一次查询把几兆文本读进内存。
 */
@Entity(tableName = "banks", indices = [Index("folderId")])
data class BankEntity(
    @PrimaryKey val id: String,
    val name: String,
    val groupName: String,
    val folderId: String?,
    val questionCount: Int,
    val chapterCount: Int,
    val updatedAt: Long
)

/** 题库文件夹，parentId 为 null 表示根目录。 */
@Entity(tableName = "folders", indices = [Index("parentId")])
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val parentId: String?,
    val sortIndex: Int
)

/** 题目。选项/答案/完形填空以 JSON 文本保存，保证与旧格式的解析结果逐字一致。 */
@Entity(
    tableName = "questions",
    primaryKeys = ["bankId", "questionId"],
    indices = [Index("questionId"), Index("chapterId")]
)
data class QuestionEntity(
    val bankId: String,
    val questionId: String,
    val number: String,
    val type: String,
    val question: String,
    val optionsJson: String,
    val answerJson: String,
    val blankAnswersJson: String,
    val clozeItemsJson: String,
    val analysis: String,
    val chapterId: String,
    val importChapterTitle: String,
    val updatedAt: Long
)

/** FSRS 记忆状态，键为 `bankId::questionId`。 */
@Entity(tableName = "fsrs_states", indices = [Index("questionId"), Index("dueAt")])
data class FsrsStateEntity(
    @PrimaryKey val cardKey: String,
    val bankId: String,
    val questionId: String,
    val stability: Double?,
    val difficulty: Double?,
    val dueAt: Long,
    val lastReviewAt: Long?,
    val reps: Int,
    val lapses: Int
)

/**
 * 追加式复习日志（append-only）。
 *
 * 只插入、不更新、不删除：既是 FSRS 参数校准的样本来源，也为将来多端同步
 * 提供可重放的增量。`rating` 取值 1=Again / 2=Hard / 3=Good / 4=Easy。
 */
@Entity(
    tableName = "review_log",
    indices = [Index("questionId"), Index("reviewTime"), Index("bankId")]
)
data class ReviewLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val bankId: String,
    val questionId: String,
    val rating: Int,
    val reviewTime: Long,
    val durationMs: Long,
    val intervalDays: Double,
    val stabilityBefore: Double?,
    val stabilityAfter: Double?
)

/** 迁移/镜像结果的统计，用于自检与报告。 */
data class StoreCounts(
    val banks: Int = 0,
    val folders: Int = 0,
    val questions: Int = 0,
    val fsrsStates: Int = 0,
    val reviewLogs: Int = 0
) {
    val isEmpty: Boolean get() = banks == 0 && folders == 0 && questions == 0 && fsrsStates == 0
}