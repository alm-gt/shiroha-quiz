package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import com.yiqiu.shirohaquiz.state.QuizRepository
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 11 批次 2：写操作与批处理。
 *
 * 核心不是「能改」，而是三道保护：破坏性操作必须 confirm、批量必须 dryRun 预览、
 * 以及文本变更后缓存必须失效。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpToolsWriteTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var bankId: String

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
        QuizRepository.importBank(
            context,
            "写作测试库",
            (1..6).map { index ->
                Question(
                    id = "w$index",
                    number = index.toString(),
                    type = QuestionType.SINGLE,
                    question = "原题干 $index",
                    options = listOf(Option("A", "甲"), Option("B", "乙")),
                    answer = listOf("A"),
                    analysis = "原解析 $index"
                )
            }
        )
        bankId = QuizRepository.banks.first().id
    }

    @After
    fun tearDown() {
        QuizRepository.resetForTesting()
        RoomStore.install(null)
    }

    private fun currentQuestion(id: String): Question =
        QuizRepository.banks.first { it.id == bankId }.questions.first { it.id == id }

    @Test
    fun updateQuestionPatchesOnlyGivenFieldsAndBumpsVersion() {
        val before = currentQuestion("w1")
        val reply = McpToolActions.updateQuestion(
            context,
            JSONObject().put("bankId", bankId).put("questionId", "w1")
                .put("patch", JSONObject().put("analysis", "新解析"))
        )
        assertTrue(reply.getBoolean("success"))
        assertTrue(reply.getBoolean("cacheInvalidated"))
        assertEquals("新解析", currentQuestion("w1").analysis)
        assertEquals("原题干 1", currentQuestion("w1").question)
        assertEquals(before.version + 1, currentQuestion("w1").version)
    }

    @Test
    fun updateOnlyAnswerDoesNotTouchCache() {
        val reply = McpToolActions.updateQuestion(
            context,
            JSONObject().put("bankId", bankId).put("questionId", "w2")
                .put("patch", JSONObject().put("answer", JSONArray().put("B")))
        )
        assertFalse("只改答案不影响渲染", reply.getBoolean("cacheInvalidated"))
        assertEquals("B", currentQuestion("w2").answer.first())
    }

    @Test
    fun updateRejectsEmptyText() {
        val error = runCatching {
            McpToolActions.updateQuestion(
                context,
                JSONObject().put("bankId", bankId).put("questionId", "w1")
                    .put("patch", JSONObject().put("question", "   "))
            )
        }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("empty_question", (error as ApiException).error)
    }

    @Test
    fun addQuestionAppendsAndReturnsId() {
        val reply = McpToolActions.addQuestion(
            context,
            JSONObject().put("bankId", bankId).put(
                "question",
                JSONObject().put("question", "新加的题").put("answer", JSONArray().put("A"))
            )
        )
        assertTrue(reply.getBoolean("success"))
        assertEquals(7, reply.getInt("total"))
        assertTrue(QuizRepository.banks.first().questions.any { it.question == "新加的题" })
    }

    @Test
    fun deleteQuestionNeedsConfirm() {
        val pending = McpToolActions.deleteQuestion(
            context,
            JSONObject().put("bankId", bankId).put("questionId", "w3")
        )
        assertTrue(pending.getBoolean("needConfirm"))
        assertEquals(6, QuizRepository.banks.first().questions.size)

        val done = McpToolActions.deleteQuestion(
            context,
            JSONObject().put("bankId", bankId).put("questionId", "w3").put("confirm", true)
        )
        assertTrue(done.getBoolean("success"))
        assertEquals(5, done.getInt("remainingCount"))
        assertTrue(QuizRepository.banks.first().questions.none { it.id == "w3" })
    }

    @Test
    fun batchUpdateDefaultsToDryRunAndDoesNotWrite() {
        val updates = JSONArray()
            .put(JSONObject().put("questionId", "w1")
                .put("patch", JSONObject().put("analysis", "批量解析 1")))
            .put(JSONObject().put("questionId", "w2")
                .put("patch", JSONObject().put("analysis", "批量解析 2")))

        val preview = McpToolActions.batchUpdateQuestions(
            context,
            JSONObject().put("bankId", bankId).put("updates", updates)
        )
        assertTrue(preview.getBoolean("dryRun"))
        assertEquals(2, preview.getInt("willUpdate"))
        assertEquals(2, preview.getJSONArray("preview").length())
        assertEquals("原解析 1", currentQuestion("w1").analysis)

        val applied = McpToolActions.batchUpdateQuestions(
            context,
            JSONObject().put("bankId", bankId).put("updates", updates).put("dryRun", false)
        )
        assertFalse(applied.getBoolean("dryRun"))
        assertEquals(2, applied.getInt("applied"))
        assertEquals("批量解析 1", currentQuestion("w1").analysis)
        assertEquals("批量解析 2", currentQuestion("w2").analysis)
    }

    @Test
    fun batchUpdateReportsMissingIds() {
        val updates = JSONArray()
            .put(JSONObject().put("questionId", "ghost").put("patch", JSONObject().put("analysis", "x")))
        val preview = McpToolActions.batchUpdateQuestions(
            context,
            JSONObject().put("bankId", bankId).put("updates", updates)
        )
        assertEquals(0, preview.getInt("willUpdate"))
        assertEquals(1, preview.getJSONArray("missing").length())
    }

    @Test
    fun batchDeleteCapsAtFiftyAndNeedsConfirm() {
        val tooMany = JSONArray()
        for (index in 0 until 51) tooMany.put("x$index")
        val capError = runCatching {
            McpToolActions.batchDeleteQuestions(
                context,
                JSONObject().put("bankId", bankId).put("questionIds", tooMany)
            )
        }.exceptionOrNull()
        assertEquals("too_many_ids", (capError as ApiException).error)

        val pending = McpToolActions.batchDeleteQuestions(
            context,
            JSONObject().put("bankId", bankId)
                .put("questionIds", JSONArray().put("w1").put("w2"))
        )
        assertTrue(pending.getBoolean("needConfirm"))
        assertEquals(6, QuizRepository.banks.first().questions.size)

        val done = McpToolActions.batchDeleteQuestions(
            context,
            JSONObject().put("bankId", bankId)
                .put("questionIds", JSONArray().put("w1").put("w2")).put("confirm", true)
        )
        assertEquals(2, done.getInt("deletedCount"))
        assertEquals(4, done.getInt("remainingCount"))
    }

    @Test
    fun retryOnceRecoversFromSingleIoFailure() {
        var attempts = 0
        val value = McpToolActions.retryOnce {
            attempts++
            if (attempts == 1) throw java.io.IOException("transient lock")
            "ok"
        }
        assertEquals("ok", value)
        assertEquals(2, attempts)
    }

    @Test
    fun retryOnceRethrowsWhenSecondAttemptAlsoFails() {
        var attempts = 0
        val error = runCatching {
            McpToolActions.retryOnce {
                attempts++
                throw java.io.IOException("still locked")
            }
        }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        assertEquals(2, attempts)
    }
}