package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import com.yiqiu.shirohaquiz.state.QuizRepository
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
import java.net.HttpURLConnection
import java.net.URL

/**
 * Round 8：Local API 的鉴权与数据结构。
 *
 * 真起一个 NanoHTTPD（随机高位端口），用 HttpURLConnection 打真实请求——
 * 比 mock `serve()` 更能证明「令牌校验没被绕过、JSON 结构没写错」。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalApiServerTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val port = 18099
    private val token = "0123456789abcdef0123456789abcdef"

    private lateinit var server: LocalApiServer

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)

        QuizRepository.importBank(
            context,
            "接口测试库",
            listOf(
                Question(
                    id = "api-q1",
                    number = "1",
                    type = QuestionType.SINGLE,
                    question = "接口测试题",
                    options = listOf(Option("A", "甲"), Option("B", "乙")),
                    answer = listOf("A")
                )
            )
        )
        server = LocalApiServer(context, token, port)
        server.start(5_000, true)
    }

    @After
    fun tearDown() {
        runCatching { server.stop() }
        QuizRepository.resetForTesting()
    }

    private fun call(
        path: String,
        method: String = "GET",
        token: String? = this.token,
        body: String? = null
    ): Pair<Int, String> {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.connectTimeout = 5_000
        connection.readTimeout = 10_000
        connection.requestMethod = method
        token?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            code to text
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun requestWithoutTokenIsRejected() {
        val (code, body) = call("/api/v1/status", token = null)
        assertEquals(401, code)
        assertEquals("unauthorized", JSONObject(body).optString("error"))
    }

    @Test
    fun requestWithWrongTokenIsRejected() {
        val (code, _) = call("/api/v1/status", token = "deadbeef")
        assertEquals(401, code)
    }

    @Test
    fun statusReturnsActiveBankAndQuestionCount() {
        val (code, body) = call("/api/v1/status")
        assertEquals(200, code)
        val json = JSONObject(body)
        assertEquals("shiroha-quiz", json.optString("app"))
        assertEquals(1, json.optInt("totalQuestions"))
        assertEquals(1, json.optInt("bankCount"))
        assertTrue(json.optString("activeBankId").isNotBlank())
    }

    @Test
    fun banksListsQuestionCounts() {
        val (code, body) = call("/api/v1/banks")
        assertEquals(200, code)
        val banks = JSONObject(body).getJSONArray("banks")
        assertEquals(1, banks.length())
        assertEquals("接口测试库", banks.getJSONObject(0).optString("name"))
        assertEquals(1, banks.getJSONObject(0).optInt("questionCount"))
    }

    @Test
    fun importCreatesBankWithParsedQuestions() {
        val payload = JSONObject()
            .put("name", "API 导入库")
            .put(
                "questions",
                org.json.JSONArray().put(
                    JSONObject()
                        .put("question", "AI 生成的题目")
                        .put("answer", org.json.JSONArray().put("A"))
                        .put("options", org.json.JSONArray().put(JSONObject().put("key", "A").put("text", "甲")))
                        .put("type", "single")
                )
            )
            .toString()

        val (code, body) = call("/api/v1/import", method = "POST", body = payload)

        assertEquals(200, code)
        assertTrue(JSONObject(body).optBoolean("ok"))
        assertEquals(
            listOf("接口测试库", "API 导入库"),
            QuizRepository.banks.map { it.name }
        )
        val imported = QuizRepository.banks.last()
        assertEquals(1, imported.questions.size)
        assertEquals("AI 生成的题目", imported.questions.first().question)
    }

    @Test
    fun importRejectsBrokenJson() {
        val (code, body) = call("/api/v1/import", method = "POST", body = "{not json")
        assertEquals(400, code)
        assertEquals("invalid_json", JSONObject(body).optString("error"))
    }

    @Test
    fun installPluginWithoutWorkspaceFailsCleanly() {
        val payload = JSONObject().put("filename", "hello.js").put("content", "console.log(1)").toString()
        val (code, body) = call("/api/v1/plugins", method = "POST", body = payload)
        assertEquals(400, code)
        assertEquals("no_workspace", JSONObject(body).optString("error"))
        assertFalse(body.isBlank())
    }

    @Test
    fun unknownPathReturns404() {
        val (code, _) = call("/api/v1/nope")
        assertEquals(404, code)
    }
}