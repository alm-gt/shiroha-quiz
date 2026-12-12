package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.BuildConfig
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 本地 HTTP 控制接口：REST（`api/v1` 系列）+ 原生 MCP（`/mcp`，SSE 传输）。
 *
 * 关键约束：
 * - 只监听局域网；默认每个请求都要 `Authorization: Bearer <token>`，免密模式需用户显式打开；
 * - 读请求同步返回；`/import` 与 `/plugins` 同步落库（调用方需要知道结果）；
 * - `/sync` 异步，立即 202；
 * - `/mcp` 是长连接：`GET` 建流，`POST /mcp/message` 收 JSON-RPC 并回 202，响应走 SSE 推回。
 *
 * 线程模型：请求处理跑在 NanoHTTPD 的工作线程上。`QuizRepository` 是「内存快照 + prefs 落盘」，
 * 不依赖主线程 Looper；SSE 推流用独立 IO 协程，二者互不阻塞。
 */
class LocalApiServer(
    private val context: Context,
    private val token: String,
    port: Int = LocalApiSettings.DEFAULT_PORT,
    private val allowAnonymous: Boolean = false,
    private val clock: () -> Long = System::currentTimeMillis
) : NanoHTTPD(port) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun serve(session: IHTTPSession): Response {
        val path = session.uri.trimEnd('/').ifBlank { "/" }
        if (!isAuthorized(session)) {
            return json(Response.Status.UNAUTHORIZED, JSONObject().put("error", "unauthorized"))
        }
        return try {
            when {
                session.method == Method.GET && path == "/api/v1/status" ->
                    json(Response.Status.OK, ShirohaApiActions.status(appContext))
                session.method == Method.GET && path == "/api/v1/banks" ->
                    json(Response.Status.OK, ShirohaApiActions.banks())
                session.method == Method.POST && path == "/api/v1/import" -> importQuestions(session)
                session.method == Method.POST && path == "/api/v1/sync" -> triggerSync()
                session.method == Method.POST && path == "/api/v1/plugins" -> installPlugin(session)
                session.method == Method.GET && path == "/mcp" -> openMcpStream()
                session.method == Method.POST && path == "/mcp/message" -> receiveMcpMessage(session)
                session.method == Method.DELETE && path == "/mcp" -> closeMcpStream(session)
                else -> json(
                    Response.Status.NOT_FOUND,
                    JSONObject().put("error", "not_found").put("path", path)
                )
            }
        } catch (error: ApiException) {
            json(
                Response.Status.BAD_REQUEST,
                JSONObject().put("error", error.error)
                    .put("message", error.message ?: error.error)
            )
        } catch (error: Throwable) {
            json(
                Response.Status.INTERNAL_ERROR,
                JSONObject().put("error", "internal").put("message", error.message ?: error::class.simpleName)
            )
        }
    }

    private fun isAuthorized(session: IHTTPSession): Boolean {
        if (allowAnonymous) return true
        val header = session.headers["authorization"].orEmpty().trim()
        val bearer = header.removePrefix("Bearer ").removePrefix("bearer ").trim()
        val alt = session.headers["x-shiroha-token"].orEmpty().trim()
        return token.isNotBlank() && (bearer == token || alt == token)
    }

    // ---------- REST ----------

    private fun importQuestions(session: IHTTPSession): Response {
        val body = readBody(session)
            ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "empty_body"))
        return json(Response.Status.OK, ShirohaApiActions.importJson(appContext, body))
    }

    private fun triggerSync(): Response {
        ShirohaApiActions.triggerSync(appContext)
        return json(
            Response.Status.ACCEPTED,
            JSONObject().put("ok", true).put("accepted", true).put("message", "已触发 WebDAV 差分同步")
        )
    }

    private fun installPlugin(session: IHTTPSession): Response {
        val body = readBody(session)
            ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "empty_body"))
        val root = runCatching { JSONObject(body) }.getOrNull()
            ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "invalid_json"))
        return json(
            Response.Status.OK,
            ShirohaApiActions.installPlugin(
                appContext,
                root.optString("filename").trim(),
                root.optString("content")
            )
        )
    }

    // ---------- MCP (SSE) ----------

    private fun openMcpStream(): Response {
        McpSessions.reapIdle(clock())
        val session = McpSessions.create()
        val response = newChunkedResponse(Response.Status.OK, "text/event-stream", session.stream)
        response.addHeader("Cache-Control", "no-cache, no-transform")
        response.addHeader("Connection", "keep-alive")
        response.addHeader("X-Accel-Buffering", "no")
        session.stream.send("endpoint", "/mcp/message?sessionId=${session.id}")
        return response
    }

    private fun receiveMcpMessage(session: IHTTPSession): Response {
        val sessionId = session.parms["sessionId"]
        val mcp = McpSessions.get(sessionId)
            ?: return json(
                Response.Status.NOT_FOUND,
                JSONObject().put("error", "session_not_found").put("sessionId", sessionId ?: "")
            )
        val body = readBody(session)
            ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "empty_body"))
        val request = runCatching { JSONObject(body) }.getOrNull()
            ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "invalid_json"))

        // 先回 202，再异步处理：MCP 客户端的响应永远从 SSE 通道回来，HTTP 只是投递确认。
        scope.launch {
            val response = runCatching { McpProtocol.handle(appContext, request) }
                .getOrElse { error ->
                    JSONObject().put("jsonrpc", "2.0")
                        .put("id", request.opt("id"))
                        .put(
                            "error",
                            JSONObject().put("code", -32603)
                                .put("message", error.message ?: "internal error")
                        )
                }
            if (response != null) {
                mcp.stream.send("message", response.toString())
            }
        }
        return newFixedLengthResponse(Response.Status.ACCEPTED, "application/json", "")
    }

    private fun closeMcpStream(session: IHTTPSession): Response {
        val sessionId = session.parms["sessionId"]
        if (sessionId != null) McpSessions.remove(sessionId)
        return json(Response.Status.OK, JSONObject().put("ok", true))
    }

    // ---------- 工具 ----------

    /**
     * 读原始请求体。
     *
     * 不能用 `parseBody`：NanoHTTPD 2.3.1 在 `Content-Type` 不带 charset 时按 US-ASCII 解码，
     * 中文会被替换成 `?` 且不可逆（axios 默认就不带 charset）。
     * 所以这里按 `Content-Length` 自己读字节，统一按 UTF-8 解；只有 chunked 传输才退回 parseBody。
     */
    private fun readBody(session: IHTTPSession): String? {
        val chunked = session.headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        val length = session.headers["content-length"]?.toIntOrNull()
        if (!chunked && length != null && length > 0) {
            val bytes = ByteArray(length)
            var read = 0
            val input = session.inputStream
            while (read < length) {
                val count = input.read(bytes, read, length - read)
                if (count <= 0) break
                read += count
            }
            return String(bytes, 0, read, Charsets.UTF_8).takeIf { it.isNotBlank() }
        }
        val files = HashMap<String, String>()
        session.parseBody(files)
        val raw = files["postData"] ?: return null
        return String(raw.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8).takeIf { it.isNotBlank() }
    }

    private fun json(status: Response.Status, body: JSONObject): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body.toString())

    val serverVersion: String get() = BuildConfig.VERSION_NAME
}