package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.BuildConfig
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.sync.webdav.sync.WebDavColdStartSync
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * 本地 HTTP 控制接口：让外部 AI（Claude Desktop / 本地 Ollama + MCP）能读写这个 App。
 *
 * 关键约束：
 * - 只监听局域网，不做公网穿透；每个请求都必须带 `Authorization: Bearer <token>`；
 * - 读请求直接同步返回；`/import` 与 `/plugins` 同步落库（调用方需要知道结果）；
 * - `/sync` 是异步的，返回 202 后就撒手——WebDAV 一次往返可能几十秒，不应阻塞调用方。
 *
 * 请求处理跑在 NanoHTTPD 的工作线程上，`QuizRepository` 的写入是「内存快照 + prefs 落盘」，
 * 不依赖主线程 Looper，因此这里不需要 post 到主线程（真机与 Robolectric 行为一致）。
 */
class LocalApiServer(
    private val context: Context,
    private val token: String,
    port: Int = LocalApiSettings.DEFAULT_PORT,
    private val clock: () -> Long = System::currentTimeMillis
) : NanoHTTPD(port) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun serve(session: IHTTPSession): Response {
        val path = session.uri.trimEnd('/').ifBlank { "/" }
        if (!isAuthorized(session)) {
            return json(Response.Status.UNAUTHORIZED, JSONObject().put("error", "unauthorized"))
        }
        return runCatching {
            when {
                session.method == Method.GET && path == "/api/v1/status" -> status()
                session.method == Method.GET && path == "/api/v1/banks" -> banks()
                session.method == Method.POST && path == "/api/v1/import" -> importQuestions(session)
                session.method == Method.POST && path == "/api/v1/sync" -> triggerSync()
                session.method == Method.POST && path == "/api/v1/plugins" -> installPlugin(session)
                else -> json(Response.Status.NOT_FOUND, JSONObject().put("error", "not_found").put("path", path))
            }
        }.getOrElse { error ->
            json(
                Response.Status.INTERNAL_ERROR,
                JSONObject().put("error", "internal").put("message", error.message ?: error::class.simpleName)
            )
        }
    }

    private fun isAuthorized(session: IHTTPSession): Boolean {
        val header = session.headers["authorization"].orEmpty().trim()
        val bearer = header.removePrefix("Bearer ").removePrefix("bearer ").trim()
        val alt = session.headers["x-shiroha-token"].orEmpty().trim()
        return token.isNotBlank() && (bearer == token || alt == token)
    }

    private fun status(): Response {
        val active = QuizRepository.activeBank()
        val body = JSONObject()
            .put("app", "shiroha-quiz")
            .put("version", BuildConfig.VERSION_NAME)
            .put("serverTime", clock())
            .put("activeBankId", active?.id ?: JSONObject.NULL)
            .put("activeBankName", active?.name ?: JSONObject.NULL)
            .put("bankCount", QuizRepository.banks.size)
            .put("totalQuestions", QuizRepository.banks.sumOf { it.questions.size })
        return json(Response.Status.OK, body)
    }

    private fun banks(): Response {
        val array = JSONArray()
        QuizRepository.banks.forEach { bank ->
            array.put(
                JSONObject()
                    .put("id", bank.id)
                    .put("name", bank.name)
                    .put("questionCount", bank.questions.size)
                    .put("folderId", bank.folderId ?: JSONObject.NULL)
                    .put("groupName", bank.groupName)
            )
        }
        return json(Response.Status.OK, JSONObject().put("banks", array).put("count", array.length()))
    }

    private fun importQuestions(session: IHTTPSession): Response {
        val body = readBody(session) ?: return json(
            Response.Status.BAD_REQUEST,
            JSONObject().put("error", "empty_body")
        )
        val root = runCatching { JSONObject(body) }.getOrElse {
            // 也接受顶层数组：直接当题目列表
            val array = runCatching { JSONArray(body) }.getOrNull()
                ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "invalid_json"))
            JSONObject().put("questions", array)
        }

        val beforeIds = QuizRepository.banks.map { it.id }.toSet()
        val message = if (root.has("questions")) {
            val name = root.optString("name").ifBlank { "AI 导入 ${clock() / 1000}" }
            val questions = parseQuestions(root.optJSONArray("questions") ?: JSONArray())
            if (questions.isEmpty()) {
                return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "no_valid_questions"))
            }
            QuizRepository.importBank(appContext, name, questions)
            "已导入 ${questions.size} 个题目到「$name」"
        } else {
            QuizRepository.importBackupJson(appContext, body)
        }
        val newIds = QuizRepository.banks.map { it.id }.filterNot { it in beforeIds }
        if (newIds.isEmpty()) {
            return json(
                Response.Status.BAD_REQUEST,
                JSONObject().put("error", "import_failed").put("message", message)
            )
        }
        val array = JSONArray()
        newIds.forEach { id ->
            QuizRepository.banks.firstOrNull { it.id == id }?.let { bank ->
                array.put(
                    JSONObject()
                        .put("id", bank.id)
                        .put("name", bank.name)
                        .put("questionCount", bank.questions.size)
                )
            }
        }
        return json(
            Response.Status.OK,
            JSONObject().put("ok", true).put("message", message).put("banks", array)
        )
    }

    private fun triggerSync(): Response {
        scope.launch {
            runCatching { WebDavColdStartSync.syncNow(appContext) }
        }
        return json(
            Response.Status.ACCEPTED,
            JSONObject().put("ok", true).put("accepted", true).put("message", "已触发 WebDAV 差分同步")
        )
    }

    private fun installPlugin(session: IHTTPSession): Response {
        val body = readBody(session) ?: return json(
            Response.Status.BAD_REQUEST,
            JSONObject().put("error", "empty_body")
        )
        val root = runCatching { JSONObject(body) }.getOrNull()
            ?: return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "invalid_json"))
        val fileName = root.optString("filename").trim()
        val content = root.optString("content")
        if (!fileName.endsWith(".js", true) && !fileName.endsWith(".css", true)) {
            return json(
                Response.Status.BAD_REQUEST,
                JSONObject().put("error", "invalid_filename").put("message", "只接受 .js / .css")
            )
        }
        if (fileName.contains('/') || fileName.contains('\\') || fileName.length > 128) {
            return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "invalid_filename"))
        }
        if (content.isBlank()) {
            return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "empty_content"))
        }
        if (content.toByteArray(Charsets.UTF_8).size > 256 * 1024) {
            return json(Response.Status.BAD_REQUEST, JSONObject().put("error", "content_too_large"))
        }
        if (VaultWorkspace.treeUri(appContext) == null) {
            return json(
                Response.Status.BAD_REQUEST,
                JSONObject().put("error", "no_workspace").put("message", "请先在 App 内设置工作区")
            )
        }
        val ok = VaultWorkspace.writePluginFile(appContext, fileName, content.toByteArray(Charsets.UTF_8))
        return if (ok) {
            json(Response.Status.OK, JSONObject().put("ok", true).put("filename", fileName))
        } else {
            json(Response.Status.INTERNAL_ERROR, JSONObject().put("error", "write_failed"))
        }
    }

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

    private fun parseQuestions(array: JSONArray): List<Question> {
        val questions = mutableListOf<Question>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val stem = item.optString("question").ifBlank { item.optString("stem") }.trim()
            if (stem.isBlank()) continue
            val options = mutableListOf<Option>()
            val optionArray = item.optJSONArray("options")
            if (optionArray != null) {
                for (optionIndex in 0 until optionArray.length()) {
                    val option = optionArray.optJSONObject(optionIndex) ?: continue
                    val key = option.optString("key").ifBlank { ('A' + optionIndex).toString() }
                    options += Option(key, option.optString("text"))
                }
            }
            val answer = mutableListOf<String>()
            item.optJSONArray("answer")?.let { answers ->
                for (answerIndex in 0 until answers.length()) {
                    answers.optString(answerIndex).takeIf { it.isNotBlank() }?.let(answer::add)
                }
            }
            if (answer.isEmpty()) item.optString("answer").takeIf { it.isNotBlank() }?.let(answer::add)
            questions += Question(
                id = item.optString("id").ifBlank { "api_${clock()}_$index" },
                number = item.optString("number").ifBlank { (index + 1).toString() },
                type = parseType(item.optString("type"), options.size),
                question = stem,
                options = options,
                answer = answer,
                analysis = item.optString("analysis")
            )
        }
        return questions
    }

    private fun parseType(raw: String, optionCount: Int): QuestionType = when (raw.lowercase()) {
        "single", "single_choice", "单选" -> QuestionType.SINGLE
        "multiple", "multi", "多选" -> QuestionType.MULTIPLE
        "judge", "true_false", "判断" -> QuestionType.JUDGE
        "blank", "fill", "填空" -> QuestionType.BLANK
        else -> if (optionCount > 0) QuestionType.SINGLE else QuestionType.BLANK
    }

    private fun json(status: Response.Status, body: JSONObject): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body.toString())
}