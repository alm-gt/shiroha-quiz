package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import com.yiqiu.shirohaquiz.state.FavoriteQuestionEntry
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.state.StudyRecord
import com.yiqiu.shirohaquiz.state.WrongQuestionEntry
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
 * Round 11 批次 1：只读工具。
 *
 * 重点验证「列得出来、分页对、过滤对、返回的是源码而不是渲染结果」。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpToolsReadTest {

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
            "数学",
            (1..25).map { index ->
                Question(
                    id = "q$index",
                    number = index.toString(),
                    type = QuestionType.SINGLE,
                    question = "第 $index 题：求 \$\\frac{$index}{2}\$ 的值",
                    options = listOf(Option("A", "选项 A"), Option("B", "选项 B")),
                    answer = listOf("A"),
                    analysis = "解析 $index"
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

    @Test
    fun listQuestionsPaginatesWithinBank() {
        val first = McpToolActions.listQuestions(context, JSONObject().put("bankId", bankId))
        assertEquals(25, first.getInt("total"))
        assertEquals(20, first.getJSONArray("questions").length())
        assertTrue(first.getBoolean("hasMore"))

        val second = McpToolActions.listQuestions(
            context,
            JSONObject().put("bankId", bankId).put("page", 2).put("pageSize", 10)
        )
        assertEquals(10, second.getJSONArray("questions").length())
        assertEquals("q11", second.getJSONArray("questions").getJSONObject(0).getString("id"))

        val last = McpToolActions.listQuestions(
            context,
            JSONObject().put("bankId", bankId).put("page", 3).put("pageSize", 10)
        )
        assertEquals(5, last.getJSONArray("questions").length())
        assertFalse(last.getBoolean("hasMore"))
    }

    @Test
    fun listQuestionsPreviewIsTruncated() {
        val reply = McpToolActions.listQuestions(context, JSONObject().put("bankId", bankId))
        val preview = reply.getJSONArray("questions").getJSONObject(0).getString("questionPreview")
        assertTrue("预览必须截断", preview.length <= McpToolActions.PREVIEW_CHARS + 1)
        assertFalse("预览里不应出现换行", preview.contains("\n"))
    }

    @Test
    fun listQuestionsFiltersWrongBookAndFavorite() {
        val question = QuizRepository.banks.first().questions[1]
        QuizRepository.wrongBook.add(
            WrongQuestionEntry(
                bankId = bankId,
                bankName = "数学",
                question = question,
                lastAnswer = listOf("B"),
                source = "练习",
                timestamp = System.currentTimeMillis()
            )
        )
        QuizRepository.favoriteQuestions.add(
            FavoriteQuestionEntry(bankId, "数学", QuizRepository.banks.first().questions[2], System.currentTimeMillis())
        )

        val wrong = McpToolActions.listQuestions(
            context,
            JSONObject().put("bankId", bankId).put("filter", "wrong_book")
        )
        assertEquals(1, wrong.getInt("total"))
        assertEquals("q2", wrong.getJSONArray("questions").getJSONObject(0).getString("id"))
        assertTrue(wrong.getJSONArray("questions").getJSONObject(0).getBoolean("isWrong"))

        val favorite = McpToolActions.listQuestions(
            context,
            JSONObject().put("bankId", bankId).put("filter", "favorite")
        )
        assertEquals(1, favorite.getInt("total"))
        assertEquals("q3", favorite.getJSONArray("questions").getJSONObject(0).getString("id"))

        val all = McpToolActions.listQuestions(context, JSONObject().put("bankId", bankId))
        assertTrue(all.getJSONArray("questions").getJSONObject(1).getBoolean("isWrong"))
        assertTrue(all.getJSONArray("questions").getJSONObject(2).getBoolean("isFavorite"))
    }

    @Test
    fun getQuestionReturnsRawLatexAndNeverHtml() {
        val reply = McpToolActions.getQuestion(
            context,
            JSONObject().put("bankId", bankId).put("questionId", "q1")
        )
        val stem = reply.getString("question")
        assertTrue("必须保留 LaTeX 定界符与源码", stem.contains("\\frac{1}{2}") && stem.contains("$"))
        assertFalse("不得返回渲染后的 HTML", stem.contains("<span") || stem.contains("class=\"katex\""))
        assertEquals("A", reply.getJSONArray("answer").getString(0))
        assertEquals("SINGLE", reply.getString("type"))
        assertTrue("必须带 FSRS 状态", reply.getJSONObject("fsrs").getBoolean("isNew"))
    }

    @Test
    fun searchQuestionsReturnsSnippetAroundKeyword() {
        QuizRepository.importBank(
            context,
            "极限练习",
            listOf(
                Question(
                    id = "lim1",
                    number = "1",
                    type = QuestionType.BLANK,
                    question = "求极限",
                    answer = listOf("1"),
                    analysis = "本题考察极限的定义与无穷小的比较，注意等价无穷小替换的适用范围。"
                )
            )
        )
        val reply = McpToolActions.searchQuestions(
            context,
            JSONObject().put("keyword", "等价无穷小").put("limit", 5)
        )
        assertEquals(1, reply.getInt("count"))
        val match = reply.getJSONArray("matches").getJSONObject(0)
        assertTrue(match.getString("snippet").contains("等价无穷小"))
        assertEquals("analysis", match.getString("field"))
    }

    @Test
    fun studyStatsAggregateTodayOnly() {
        QuizRepository.studyRecords.add(
            StudyRecord(
                id = "r1",
                bankId = bankId,
                bankName = "数学",
                source = "练习",
                title = "练习",
                total = 10,
                correct = 8,
                timestamp = System.currentTimeMillis(),
                durationSeconds = 60
            )
        )
        QuizRepository.studyRecords.add(
            StudyRecord(
                id = "r0",
                bankId = bankId,
                bankName = "数学",
                source = "练习",
                title = "旧记录",
                total = 5,
                correct = 1,
                timestamp = System.currentTimeMillis() - 40L * 24 * 3600 * 1000
            )
        )
        val today = McpToolActions.getStudyStats(context, JSONObject().put("period", "today"))
        assertEquals(10, today.getInt("answered"))
        assertEquals(0.8, today.getDouble("correctRate"), 0.0001)
        assertEquals(25, today.getInt("totalQuestions"))

        val all = McpToolActions.getStudyStats(context, JSONObject().put("period", "all"))
        assertEquals(15, all.getInt("answered"))
        assertEquals("两条记录分属两天", 2, all.getJSONArray("dailyBreakdown").length())
    }

    @Test
    fun invalidFilterAndUnknownBankAreRejected() {
        val badFilter = runCatching {
            McpToolActions.listQuestions(context, JSONObject().put("bankId", bankId).put("filter", "xxx"))
        }
        assertTrue(badFilter.exceptionOrNull() is ApiException)

        val badBank = runCatching {
            McpToolActions.listQuestions(context, JSONObject().put("bankId", "nope"))
        }
        assertEquals("bank_not_found", (badBank.exceptionOrNull() as ApiException).error)
    }
}