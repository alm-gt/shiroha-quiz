package com.yiqiu.shirohaquiz.api

import android.content.Context
import android.util.Log
import com.yiqiu.shirohaquiz.core.logging.AppLog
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
 * - `/mcp` 双轨：
 *   - `GET` + `Accept: text/event-stream` → SSE 长连接（先推 endpoint 事件，响应走流回来）；
 *   - `POST` → Streamable HTTP，一问一答，JSON-RPC 结果直接作为 HTTP body 返回（200）；
 *   - `GET` 但不接受 SSE → 返回服务信息 JSON（浏览器直接打开不会挂住）。
 * - `/api/v1/ping` 不鉴权，返回 `pong`，用于在手机浏览器里确认服务真的活着。
 *
 * 线程模型：请求处理跑在 NanoHTTPD 的工作线程上。`QuizRepository` 是「内存快照 + prefs 落盘」，
 * 不依赖主线程 Looper；SSE 推流用独立 IO 协程，二者互不阻塞。
 */
class LocalApiServer(
    private val context: Context,
    private val token: String,
    port: Int = LocalApiSettings.DEFAULT_PORT,
    private val allowAnonymous: Boolean = false,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * 显式绑定主机名。默认 `0.0.0.0`（全部网卡），「仅本机访问」时为 `127.0.0.1`。
     *
     * 必须走 `NanoHTTPD(hostname, port)`：单参构造在部分 ROM 的 IPv4/IPv6 双栈环境里
     * 会只绑到一个协议族，表现为 `127.0.0.1:8080` 直接超时。
     */
    private val bindHost: String = "0.0.0.0"
) : NanoHTTPD(bindHost, port) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun serve(session: IHTTPSession): Response {
        val path = session.uri.trimEnd('/').ifBlank { "/" }
        Log.d(TAG, "serve ${session.method} $path from ${session.remoteIpAddress}")

        // 健康检查不鉴权：浏览器直接打开 http://127.0.0.1:8080/api/v1/ping 就该看到 pong
        if (session.method == Method.GET && path == "/api/v1/ping") {
            return newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", "pong")
        }
        if (!isAuthorized(session)) {
            Log.d(TAG, "401 $path (token mismatch, allowAnonymous=$allowAnonymous)")
            AppLog.w("API", "401 未授权：${session.method} $path（来源 ${session.remoteIpAddress}）")
            return json(Response.Status.UNAUTHORIZED, JSONObject().put("error", "unauthorized"))
        }
        return try {
            when {
                session.method == Method.GET && path == "/api/v1/status" ->
                    json(Response.Status.OK, ShirohaApiActions.status(appContext))
                session.method == Method.GET && path == "/api/v1/banks" ->
                    json(Response.Status.OK, ShirohaApiActions.banks())
                session.method == Method.GET && path == "/api/v1/logs" ->
                    json(Response.Status.OK, ShirohaApiActions.logs(appContext, session.parameters))
                session.method == Method.POST && path == "/api/v1/import" -> importQuestions(session)
                session.method == Method.POST && path == "/api/v1/sync" -> triggerSync()
                session.method == Method.POST && path == "/api/v1/plugins" -> installPlugin(session)
                session.method == Method.GET && path == "/mcp" -> handleMcpGet(session)
                session.method == Method.POST && path == "/mcp" -> handleMcpPost(session)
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

    // ---------- MCP（SSE + Streamable HTTP 双轨） ----------

    /**
     * `GET /mcp` 的分流。
     *
     * - `Accept` 含 `text/event-stream` → 老的 SSE 握手，建长连接；
     * - 否则（浏览器直接打开、探活脚本）→ 返回一段 JSON 说明，**绝不能让浏览器转圈**
     *   （SSE 响应体对浏览器是永不结束的流，这正是不加判断会出现「8080 超时」的原因之一）。
     */
    private fun handleMcpGet(session: IHTTPSession): Response {
        val accept = session.headers["accept"].orEmpty()
        return if (accept.contains("text/event-stream", ignoreCase = true)) {
            openMcpStream()
        } else {
            Log.d(TAG, "GET /mcp without SSE Accept -> info json")
            json(
                Response.Status.OK,
                JSONObject()
                    .put("name", McpProtocol.SERVER_NAME)
                    .put("version", McpProtocol.SERVER_VERSION)
                    .put("protocolVersion", McpProtocol.PROTOCOL_VERSION)
                    .put("transport", "sse+streamable-http")
                    .put("endpoints", JSONObject().put("sse", "GET /mcp (Accept: text/event-stream)")
                        .put("message", "POST /mcp/message?sessionId=...")
                        .put("streamableHttp", "POST /mcp"))
                    .put("hint", "POST 一个 JSON-RPC 2.0 请求到这里即可，一问一答，不需要长连接。")
            )
        }
    }

    /**
     * `POST /mcp`：Streamable HTTP。
     *
     * 与 SSE 的区别只有传输层——解析同一份 JSON-RPC，同步交给 [McpProtocol.handle]，
     * 结果直接作为 HTTP body 返回 200。通知类请求（没有 id）按规范回 202 空体。
     */
    private fun handleMcpPost(session: IHTTPSession): Response {
        val body = readBody(session)
        if (body == null) {
            Log.d(TAG, "POST /mcp empty body")
            return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "empty_body"))
        }
        val request = runCatching { JSONObject(body) }.getOrNull()
        if (request == null) {
            Log.d(TAG, "POST /mcp invalid json: ${body.take(120)}")
            return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "invalid_json"))
        }
        Log.d(TAG, "POST /mcp method=${request.optString("method")} id=${request.opt("id")}")
        val response = runCatching { McpProtocol.handle(appContext, request) }
            .getOrElse { error ->
                Log.w(TAG, "POST /mcp handler failed", error)
                JSONObject().put("jsonrpc", "2.0")
                    .put("id", request.opt("id"))
                    .put(
                        "error",
                        JSONObject().put("code", -32603)
                            .put("message", error.message ?: "internal error")
                    )
            }
        if (response == null) {
            // notification：没有 id，按 Streamable HTTP 规范回 202 且不带 body
            return newFixedLengthResponse(Response.Status.ACCEPTED, "application/json", "")
        }
        return newFixedLengthResponse(
            Response.Status.OK,
            "application/json; charset=utf-8",
            response.toString()
        )
    }

    /**
     * `POST /mcp/message?sessionId=...`：SSE 轨道的请求投递口。
     *
     * 先回 202，再异步处理：MCP 客户端的响应永远从 SSE 通道回来，HTTP 只是投递确认。
     */
    private fun receiveMcpMessage(session: IHTTPSession): Response {
        val sessionId = session.parms["sessionId"]
        val mcp = McpSessions.get(sessionId)
        if (mcp == null) {
            Log.d(TAG, "POST /mcp/message unknown session=$sessionId")
            return json(
                Response.Status.NOT_FOUND,
                JSONObject().put("error", "session_not_found").put("sessionId", sessionId ?: "")
            )
        }
        val body = readBody(session)
            ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "empty_body"))
        val request = runCatching { JSONObject(body) }.getOrNull()
            ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "invalid_json"))
        Log.d(TAG, "SSE message method=${request.optString("method")} session=$sessionId")

        scope.launch {
            val response = runCatching { McpProtocol.handle(appContext, request) }
                .getOrElse { error ->
                    Log.w(TAG, "SSE handler failed", error)
                    JSONObject().put("jsonrpc", "2.0")
                        .put("id", request.opt("id"))
                        .put(
                            "error",
                            JSONObject().put("code", -32603)
                                .put("message", error.message ?: "internal error")
                        )
                }
            if (response != null) {
                runCatching { mcp.stream.send("message", response.toString()) }
                    .onFailure { Log.w(TAG, "SSE push failed, session=$sessionId", it) }
            }
        }
        return newFixedLengthResponse(Response.Status.ACCEPTED, "application/json", "")
    }

    private fun openMcpStream(): Response {
        McpSessions.reapIdle(clock())
        val session = McpSessions.create()
        Log.d(TAG, "SSE session opened: ${session.id} (active=${McpSessions.activeCount()})")
        val response = newChunkedResponse(Response.Status.OK, "text/event-stream", session.stream)
        response.addHeader("Cache-Control", "no-cache, no-transform")
        response.addHeader("Connection", "keep-alive")
        response.addHeader("X-Accel-Buffering", "no")
        session.stream.send("endpoint", "/mcp/message?sessionId=${session.id}")
        return response
    }

    private fun closeMcpStream(session: IHTTPSession): Response {
        val sessionId = session.parms["sessionId"]
        Log.d(TAG, "DELETE /mcp sessionId=$sessionId")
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

    companion object {
        /** `adb logcat -s ShirohaMcp` 就能看到全部服务端打点。 */
        const val TAG = "ShirohaMcp"
    }
}