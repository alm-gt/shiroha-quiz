package com.yiqiu.shirohaquiz.core.scheduler

import io.github.openspacedrepetition.Card
import io.github.openspacedrepetition.Rating
import io.github.openspacedrepetition.Scheduler
import io.github.openspacedrepetition.State
import java.time.Duration
import java.time.Instant

/**
 * 单张卡片在 FSRS 侧的持久化状态。
 *
 * 只保存算法需要的量：stability / difficulty 是 FSRS 的记忆参数，
 * dueAt 与 lastReviewAt 用于还原调度时间线。
 */
data class FsrsCardState(
    val stability: Double? = null,
    val difficulty: Double? = null,
    val dueAt: Long = 0L,
    val lastReviewAt: Long? = null,
    val reps: Int = 0,
    val lapses: Int = 0
) {
    val isNew: Boolean get() = lastReviewAt == null
}

/** 一次作答后 FSRS 给出的调度结果。 */
data class FsrsReviewResult(
    val state: FsrsCardState,
    val dueAt: Long,
    val intervalDays: Double,
    val rating: Rating
)

/**
 * Shiroha 题目模型 ↔ FSRS Card 的适配层。
 *
 * 评分映射：Again=1 / Hard=2 / Good=3 / Easy=4。
 * 算法本身由 `io.github.open-spaced-repetition:fsrs` 提供（FSRS-6 权重），
 * 这里只负责模型转换、时间轴换算和空值兜底。
 */
object FsrsAdapter {

    /** FSRS 评分常量，和 [io.github.openspacedrepetition.Rating] 的取值一一对应。 */
    const val AGAIN = 1
    const val HARD = 2
    const val GOOD = 3
    const val EASY = 4

    private const val MILLIS_PER_DAY = 86_400_000.0

    private val scheduler: Scheduler by lazy { Scheduler.builder().build() }

    fun ratingOf(quality: Int): Rating = when (quality.coerceIn(AGAIN, EASY)) {
        AGAIN -> Rating.AGAIN
        HARD -> Rating.HARD
        GOOD -> Rating.GOOD
        else -> Rating.EASY
    }

    /** 由答对/答错推导质量分：答错必然 Again，答对按连续答对次数升级。 */
    fun qualityFor(correct: Boolean, streakCorrectCount: Int): Int = when {
        !correct -> AGAIN
        streakCorrectCount >= 2 -> EASY
        else -> GOOD
    }

    fun initialState(): FsrsCardState = FsrsCardState()

    fun toCard(questionId: String, state: FsrsCardState): Card {
        val builder = Card.builder()
            .cardId(stableCardId(questionId))
            .state(if (state.isNew) State.LEARNING else State.REVIEW)
            .stability(state.stability)
            .difficulty(state.difficulty)
        state.lastReviewAt?.let { builder.lastReview(Instant.ofEpochMilli(it)) }
        if (state.dueAt > 0L) builder.due(Instant.ofEpochMilli(state.dueAt))
        return builder.build()
    }

    /**
     * 计算下一次复习时间。
     *
     * @param questionId 题目稳定标识，用于生成 FSRS cardId
     * @param rating 1=Again 2=Hard 3=Good 4=Easy
     * @param state 该题当前 FSRS 状态，新题为 [initialState]
     * @param now 本次作答时间戳（毫秒）
     */
    fun calculateNextReview(
        questionId: String,
        rating: Int,
        state: FsrsCardState = initialState(),
        now: Long = System.currentTimeMillis()
    ): FsrsReviewResult {
        val card = toCard(questionId, state)
        val result = scheduler.reviewCard(card, ratingOf(rating), Instant.ofEpochMilli(now))
        val reviewed = result.card()
        val dueAt = reviewed.due?.toEpochMilli() ?: now
        val intervalDays = Duration.between(Instant.ofEpochMilli(now), Instant.ofEpochMilli(dueAt))
            .toMillis() / MILLIS_PER_DAY
        val lapsed = rating == AGAIN
        return FsrsReviewResult(
            state = FsrsCardState(
                stability = reviewed.stability,
                difficulty = reviewed.difficulty,
                dueAt = dueAt,
                lastReviewAt = now,
                reps = state.reps + 1,
                lapses = state.lapses + if (lapsed) 1 else 0
            ),
            dueAt = dueAt,
            intervalDays = intervalDays,
            rating = ratingOf(rating)
        )
    }

    /** 记忆保持率预估，用于错题本展示“还能记住多少”。 */
    fun retrievability(state: FsrsCardState, questionId: String, now: Long): Double {
        if (state.isNew || state.stability == null) return 0.0
        return runCatching {
            scheduler.getCardRetrievability(toCard(questionId, state), Instant.ofEpochMilli(now))
        }.getOrDefault(0.0)
    }

    /** 题目 id 可能是长字符串或 UUID，折叠成 Int 作为 FSRS cardId。 */
    fun stableCardId(questionId: String): Int {
        var hash = 0
        for (ch in questionId) {
            hash = 31 * hash + ch.code
        }
        return if (hash == Int.MIN_VALUE) 1 else kotlin.math.abs(hash)
    }
}