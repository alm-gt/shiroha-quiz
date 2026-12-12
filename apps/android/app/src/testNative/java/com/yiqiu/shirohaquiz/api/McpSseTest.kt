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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Round 9：原生 MCP 的 SSE 握手。
 *
 * 真起服务器、真开 SSE 长连接、真发 JSON-RPC，断言响应是从**流里推回来**的——
 * 如果为了省事把响应塞进 HTTP body，这个测试拿到的会是空事件。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpSseTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val port = 18098
    private val token = "0123456789abcdef0123456789abcdef"

    private lateinit var server: LocalApiServer

    private data class SseEvent(val event: String, val data: String)

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
        QuizRepository.importBank(
            context,
            "MCP 测试库",
            listOf(
                Question(
                    id = "mcp-q1",
                    number = "1",
                    type = QuestionType.SINGLE,
                    question = "MCP 测试题",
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

    private fun post(path: String, body: String): Int {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.connectTimeout = 5_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.doOutput = true
        connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        return try {
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    /** 开一条 SSE 流并把事件塞进队列，后台线程负责持续读。 */
    private fun openStream(events: LinkedBlockingQueue<SseEvent>): HttpURLConnection {
        val connection = URL("http://127.0.0.1:$port/mcp").openConnection() as HttpURLConnection
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Accept", "text/event-stream")
        connection.connectTimeout = 5_000
        connection.readTimeout = 20_000
        Thread {
            runCatching {
                BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                    var event: String? = null
                    val data = StringBuilder()
                    while (true) {
                        val line = reader.readLine() ?: break
                        when {
                            line.isEmpty() -> {
                                if (event != null) {
                                    events.offer(SseEvent(event, data.toString()))
                                }
                                event = null
                                data.setLength(0)
                            }
                            line.startsWith("event:") -> event = line.removePrefix("event:").trim()
                            line.startsWith("data:") -> {
                                if (data.isNotEmpty()) data.append('\n')
                                data.append(line.removePrefix("data:").trim())
                            }
                            line.startsWith(":") -> Unit // keep-alive
                        }
                    }
                }
            }
        }.apply { isDaemon = true }.start()
        return connection
    }

    private fun request(method: String, id: Int = 1, params: JSONObject? = null): String {
        val json = JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method)
        if (params != null) json.put("params", params)
        return json.toString()
    }

    @Test
    fun handshakeDeliversInitializeOverSse() {
        val events = LinkedBlockingQueue<SseEvent>()
        val connection = openStream(events)
        try {
            val endpoint = events.poll(5, TimeUnit.SECONDS)
            assertTrue("应收到 endpoint 事件", endpoint != null)
            assertEquals("endpoint", endpoint!!.event)
            assertTrue(
                "endpoint 应带 sessionId：${endpoint.data}",
                endpoint.data.contains("/mcp/message?sessionId=")
            )
            val sessionId = endpoint.data.substringAfter("sessionId=").trim()
            assertTrue(sessionId.isNotBlank())

            assertEquals(202, post("/mcp/message?sessionId=$sessionId", request("initialize")))

            val message = events.poll(5, TimeUnit.SECONDS)
            assertTrue("应从 SSE 收到 initialize 响应", message != null)
            assertEquals("message", message!!.event)
            val response = JSONObject(message.data)
            assertEquals("2.0", response.optString("jsonrpc"))
            assertEquals(1, response.optInt("id"))
            val result = response.getJSONObject("result")
            assertEquals("shiroha-quiz", result.getJSONObject("serverInfo").optString("name"))
            assertEquals("2024-11-05", result.optString("protocolVersion"))
            assertTrue(result.getJSONObject("capabilities").has("tools"))
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun toolsListAndCallGoThroughTheStream() {
        val events = LinkedBlockingQueue<SseEvent>()
        val connection = openStream(events)
        try {
            val sessionId = events.poll(5, TimeUnit.SECONDS)!!.data.substringAfter("sessionId=").trim()

            post("/mcp/message?sessionId=$sessionId", request("tools/list", id = 2))
            val listResponse = JSONObject(events.poll(5, TimeUnit.SECONDS)!!.data)
            val tools = listResponse.getJSONObject("result").getJSONArray("tools")
            // Round 11：工具从 4 个扩到 16 个，这里只锁协议通路，不再锁死数量
            assertTrue(tools.length() >= 4)
            val names = (0 until tools.length()).map { tools.getJSONObject(it).optString("name") }.toSet()
            assertTrue(
                names.containsAll(setOf("import_questions", "trigger_sync", "install_plugin", "get_status"))
            )

            val callParams = JSONObject()
                .put("name", "get_status")
                .put("arguments", JSONObject())
            post("/mcp/message?sessionId=$sessionId", request("tools/call", id = 3, params = callParams))
            val callResponse = JSONObject(events.poll(5, TimeUnit.SECONDS)!!.data)
            val result = callResponse.getJSONObject("result")
            assertEquals(false, result.optBoolean("isError", true))
            val text = result.getJSONArray("content").getJSONObject(0).optString("text")
            val status = JSONObject(text)
            assertEquals(1, status.optInt("totalQuestions"))
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun anonymousModeSkipsToken() {
        server.stop()
        val anonymous = LocalApiServer(context, token, port, allowAnonymous = true)
        anonymous.start(5_000, true)
        try {
            val connection = URL("http://127.0.0.1:$port/api/v1/status").openConnection() as HttpURLConnection
            connection.connectTimeout = 5_000
            assertEquals(200, connection.responseCode)
            connection.disconnect()
        } finally {
            anonymous.stop()
        }
    }

    @Test
    fun unknownSessionIsRejected() {
        val code = post("/mcp/message?sessionId=nope", request("initialize"))
        assertEquals(404, code)
    }
}