package com.yiqiu.shirohaquiz.plugins

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.text.MathPluginHost
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 7 桥接回归：插件通过 `ShirohaBridge.reportDuration(5000)` 上报的耗时，
 * 必须真正落到 Room 的 review_log（而不是丢弃在内存里）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PluginBridgeDurationTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
    }

    @After
    fun tearDown() {
        MathPluginHost.bridge = null
        QuizRepository.resetForTesting()
    }

    @Test
    fun `reportDuration writes non zero duration into review log`() {
        val question = Question(
            id = "plugin-q1",
            number = "1",
            type = QuestionType.SINGLE,
            question = "插件耗时测试题",
            options = listOf(Option("A", "甲"), Option("B", "乙")),
            answer = listOf("A")
        )
        QuizRepository.importBank(context, "插件测试库", listOf(question))
        assertTrue(
            QuizRepository.startPracticeSession(
                questionCount = 1,
                allowedTypes = setOf(QuestionType.SINGLE),
                randomize = false
            )
        )
        // 故意答错：只有进出错题本 / 已有记忆状态的题才会走 FSRS 调度并留下 review_log
        QuizRepository.toggleAnswer("B", multiple = false)
        assertNotNull(QuizRepository.submitPracticeQuestion())
        assertTrue(RoomStore.awaitIdle())

        val before = RoomStore.reviewLogs(limit = 5)
        assertTrue("交卷后应先有一条日志", before.isNotEmpty())
        assertEquals("默认耗时是 0（等待插件补全）", 0L, before.first().durationMs)

        val bridge = QuizPluginBridge(context)
        MathPluginHost.bridge = bridge

        assertTrue("桥接应返回写入成功", bridge.reportDuration(5_000L))
        assertTrue(RoomStore.awaitIdle())

        val after = RoomStore.reviewLogs(limit = 5)
        assertEquals(5_000L, after.first().durationMs)
        assertEquals("只补字段，不新增日志行", before.size, after.size)
    }

    @Test
    fun `invalid duration is rejected`() {
        val bridge = QuizPluginBridge(context)
        assertEquals(false, bridge.reportDuration(0L))
        assertEquals(false, bridge.reportDuration(-1L))
    }

    @Test
    fun `getQuestionData exposes current question json`() {
        val question = Question(
            id = "plugin-q2",
            number = "2",
            type = QuestionType.SINGLE,
            question = "题干内容",
            options = listOf(Option("A", "甲")),
            answer = listOf("A")
        )
        QuizRepository.importBank(context, "插件测试库2", listOf(question))
        QuizRepository.startPracticeSession(
            questionCount = 1,
            allowedTypes = setOf(QuestionType.SINGLE),
            randomize = false
        )
        val json = QuizPluginBridge(context).getQuestionData()
        assertTrue(json.contains("\"id\":\"plugin-q2\""))
        assertTrue(json.contains("题干内容"))
    }
}