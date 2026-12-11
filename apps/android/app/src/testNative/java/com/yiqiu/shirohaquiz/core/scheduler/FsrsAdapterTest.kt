package com.yiqiu.shirohaquiz.core.scheduler

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FsrsAdapterTest {

    private val questionId = "q-abc-123"
    private val t0 = 1_763_000_000_000L
    private val day = 86_400_000L

    @Test
    fun `two consecutive Good ratings increase the interval`() {
        val first = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, FsrsAdapter.initialState(), t0)
        val second = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, first.state, first.dueAt)

        assertEquals(1, first.state.reps)
        assertEquals(2, second.state.reps)
        assertTrue(
            "第二次 Good 的间隔 (${second.intervalDays}d) 应大于第一次 (${first.intervalDays}d)",
            second.intervalDays > first.intervalDays
        )
        assertTrue("第二次 Good 应进入天级复习", second.intervalDays >= 1.0)
        assertTrue("stability 应随复习增长", (second.state.stability ?: 0.0) > (first.state.stability ?: 0.0))
    }

    @Test
    fun `a single Again resets the interval to a very small value`() {
        var result = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, FsrsAdapter.initialState(), t0)
        result = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, result.state, result.dueAt)
        result = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, result.state, result.dueAt)
        val beforeLapse = result.intervalDays
        assertTrue("前提： lapse 前已是天级间隔", beforeLapse >= 1.0)

        val lapsed = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.AGAIN, result.state, result.dueAt)
        assertTrue(
            "Again 后间隔 (${lapsed.intervalDays}d) 应回落为半天以内",
            lapsed.intervalDays < 0.5
        )
        assertTrue("Again 后的到期时间应落在原到期日之后的半天内", lapsed.dueAt - result.dueAt < day / 2)
        assertEquals(1, lapsed.state.lapses)
        assertEquals(4, lapsed.state.reps)
    }

    @Test
    fun `easy outruns good on an identical card`() {
        val base = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, FsrsAdapter.initialState(), t0)
        val good = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, base.state, base.dueAt)
        val easy = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.EASY, base.state, base.dueAt)
        assertTrue(easy.intervalDays >= good.intervalDays)
    }

    @Test
    fun `rating mapping covers 1 to 4 and clamps out of range values`() {
        assertEquals(1, FsrsAdapter.ratingOf(1).value)
        assertEquals(2, FsrsAdapter.ratingOf(2).value)
        assertEquals(3, FsrsAdapter.ratingOf(3).value)
        assertEquals(4, FsrsAdapter.ratingOf(4).value)
        assertEquals(4, FsrsAdapter.ratingOf(99).value)
        assertEquals(1, FsrsAdapter.ratingOf(-3).value)
    }

    @Test
    fun `derived quality follows correctness and streak`() {
        assertEquals(FsrsAdapter.AGAIN, FsrsAdapter.qualityFor(correct = false, streakCorrectCount = 5))
        assertEquals(FsrsAdapter.GOOD, FsrsAdapter.qualityFor(correct = true, streakCorrectCount = 1))
        assertEquals(FsrsAdapter.EASY, FsrsAdapter.qualityFor(correct = true, streakCorrectCount = 2))
    }

    @Test
    fun `schedule survives a long offline gap`() {
        val first = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, FsrsAdapter.initialState(), t0)
        val late = first.dueAt + 30 * day
        val result = FsrsAdapter.calculateNextReview(questionId, FsrsAdapter.GOOD, first.state, late)
        assertTrue("逾期复习仍应给出未来时间", result.dueAt > late)
    }
}