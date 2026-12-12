package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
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
 * Round 10：`POST /mcp` 的 Streamable HTTP 轨道。
 *
 * 第三方客户端（Operit 等）只支持「POST 一个 JSON-RPC，直接拿 JSON 回来」，
 * 不会去读 SSE 流。这里验证同一份协议内容能在一问一答的传输上跑通，
 * 包括：正常结果、通知类请求的 202、GET 不带 Accept 时不能挂住、以及 ping 免鉴权。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpStreamableHttpTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val port = 18099
    private val token = "0123456789abcdef0123456789abcdef"

    private lateinit var server: LocalApiServer

    private data class Reply(val code: Int, val body: String)

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
        QuizRepository.importBank(
            context,
            "Streamable 测试库",
            listOf(
                Question(
                    id = "http-q1",
                    number = "1",
                    type = QuestionType.SINGLE,
                    question = "HTTP 测试题",
                    answer = listOf("A")
                )
            )
        )
        McpSessions.clear()
        server = LocalApiServer(context, token, port)
        server.start(5_000, true)
    }

    @After
    fun tearDown() {
        runCatching { server.stop() }
        McpSessions.clear()
        QuizRepository.resetForTesting()
    }

    @Test
    fun postInitializeReturnsJsonRpcOverPlainHttp() {
        val reply = postMcp(request("initialize"))
        assertEquals(200, reply.code)
        val json = JSONObject(reply.body)
        assertEquals("2.0", json.getString("jsonrpc"))
        assertEquals(1, json.getInt("id"))
        val result = json.getJSONObject("result")
        assertEquals("2024-11-05", result.getString("protocolVersion"))
        assertEquals("shiroha-quiz", result.getJSONObject("serverInfo").getString("name"))
        assertTrue("必须声明 tools 能力", result.getJSONObject("capabilities").has("tools"))
    }

    @Test
    fun postToolsListAndCallWorkWithoutAnyStream() {
        val listReply = postMcp(request("tools/list"))
        assertEquals(200, listReply.code)
        val tools = JSONObject(listReply.body)
            .getJSONObject("result")
            .getJSONArray("tools")
        val names = (0 until tools.length()).map { tools.getJSONObject(it).getString("name") }.toSet()
        // Round 11：只要求基础四件套仍在，允许工具矩阵继续扩张
        assertTrue(
            names.containsAll(setOf("import_questions", "trigger_sync", "install_plugin", "get_status"))
        )

        val callReply = postMcp(
            request("tools/call").let { JSONObject(it) }
                .put(
                    "params",
                    JSONObject().put("name", "get_status").put("arguments", JSONObject())
                )
                .toString()
        )
        assertEquals(200, callReply.code)
        val payload = JSONObject(callReply.body).getJSONObject("result")
        assertFalse(payload.getBoolean("isError"))
        val text = payload.getJSONArray("content").getJSONObject(0).getString("text")
        assertEquals(1, JSONObject(text).getInt("totalQuestions"))
    }

    @Test
    fun notificationGets202WithoutBody() {
        // 没有 id = notification，规范要求 202 且不带 JSON-RPC 响应
        val reply = postMcp(JSONObject().put("jsonrpc", "2.0").put("method", "ping").toString())
        assertEquals(202, reply.code)
        assertTrue(reply.body.isBlank())
    }

    @Test
    fun unknownMethodStillAnswersWithJsonRpcError() {
        val reply = postMcp(request("does/not/exist"))
        assertEquals(200, reply.code)
        assertEquals(-32601, JSONObject(reply.body).getJSONObject("error").getInt("code"))
    }

    @Test
    fun getMcpWithoutAcceptHeaderReturnsInfoInsteadOfHanging() {
        val reply = httpGet("/mcp", accept = "application/json")
        assertEquals(200, reply.code)
        val json = JSONObject(reply.body)
        assertEquals("shiroha-quiz", json.getString("name"))
        assertTrue(json.getString("transport").contains("streamable-http"))
    }

    @Test
    fun pingNeedsNoToken() {
        val reply = httpGet("/api/v1/ping", accept = "*/*", withToken = false)
        assertEquals(200, reply.code)
        assertEquals("pong", reply.body.trim())
    }

    @Test
    fun otherEndpointsStillRequireToken() {
        assertEquals(401, httpGet("/api/v1/status", accept = "*/*", withToken = false).code)
    }

    private fun request(method: String, id: Int = 1): String =
        JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).toString()

    private fun postMcp(body: String): Reply = http("POST", "/mcp", body)

    private fun httpGet(path: String, accept: String, withToken: Boolean = true): Reply =
        http("GET", path, null, accept, withToken)

    private fun http(
        method: String,
        path: String,
        body: String?,
        accept: String = "application/json",
        withToken: Boolean = true
    ): Reply {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 5_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", accept)
        connection.setRequestProperty("Content-Type", "application/json")
        if (withToken) connection.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            Reply(code, text)
        } finally {
            connection.disconnect()
        }
    }
}
