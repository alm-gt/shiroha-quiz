package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.core.text.MathDomCache
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import com.yiqiu.shirohaquiz.state.QuizRepository
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 11：写操作与 DOM 缓存的联动。
 *
 * 题干/解析被改写后，旧文本的排版缓存必须真的消失——既要内存里没了，也要 Room 里没了，
 * 否则下次命中会把过期排版复用到新内容上。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpToolsCacheTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private lateinit var bankId: String
    private val oldStem = "求 \$\\frac{1}{2}\$ 的极限"
    private val oldAnalysis = "旧解析 \$x^2\$"

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
        MathDomCache.clear()
        QuizRepository.importBank(
            context,
            "缓存测试库",
            listOf(
                Question(
                    id = "c1",
                    number = "1",
                    type = QuestionType.SINGLE,
                    question = oldStem,
                    options = listOf(Option("A", "甲")),
                    answer = listOf("A"),
                    analysis = oldAnalysis
                )
            )
        )
        bankId = QuizRepository.banks.first().id
    }

    @After
    fun tearDown() {
        MathDomCache.clear()
        QuizRepository.resetForTesting()
        RoomStore.install(null)
    }

    @Test
    fun updatingTextInvalidatesBothMemoryAndRoomCache() {
        MathDomCache.put(context, oldStem, "<span class=\"katex\">旧排版</span>")
        MathDomCache.put(context, oldAnalysis, "<span class=\"katex\">旧解析排版</span>")
        RoomStore.awaitIdle()
        assertEquals(2, RoomStore.renderedHtmlCount())

        val reply = McpToolActions.updateQuestion(
            context,
            JSONObject().put("bankId", bankId).put("questionId", "c1")
                .put("patch", JSONObject().put("question", "新题干 \$\\frac{3}{4}\$"))
        )
        assertEquals(true, reply.getBoolean("cacheInvalidated"))

        assertNull("内存缓存必须失效", MathDomCache.get(oldStem))
        RoomStore.awaitIdle()
        assertEquals("只剩解析那条", 1, RoomStore.renderedHtmlCount())
    }

    @Test
    fun deletingQuestionClearsItsCache() {
        MathDomCache.put(context, oldStem, "<b>排版</b>")
        RoomStore.awaitIdle()

        McpToolActions.deleteQuestion(
            context,
            JSONObject().put("bankId", bankId).put("questionId", "c1").put("confirm", true)
        )
        assertNull(MathDomCache.get(oldStem))
        RoomStore.awaitIdle()
        assertEquals(0, RoomStore.renderedHtmlCount())
    }

    @Test
    fun batchUpdateInvalidatesEveryChangedText() {
        QuizRepository.importBank(
            context,
            "第二库",
            listOf(
                Question(
                    id = "d1",
                    number = "1",
                    type = QuestionType.BLANK,
                    question = "第二库题干 \$a\$",
                    answer = listOf("1"),
                    analysis = "第二库解析"
                )
            )
        )
        val secondBankId = QuizRepository.banks.first { it.name == "第二库" }.id
        MathDomCache.put(context, "第二库题干 \$a\$", "<i>旧</i>")
        RoomStore.awaitIdle()

        McpToolActions.batchUpdateQuestions(
            context,
            JSONObject().put("bankId", secondBankId)
                .put(
                    "updates",
                    JSONArray().put(
                        JSONObject().put("questionId", "d1")
                            .put("patch", JSONObject().put("question", "第二库新题干 \$b\$"))
                    )
                )
                .put("dryRun", false)
        )
        assertNull(MathDomCache.get("第二库题干 \$a\$"))
        RoomStore.awaitIdle()
        assertEquals(0, RoomStore.renderedHtmlCount())
    }
}