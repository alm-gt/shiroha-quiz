package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.BuildConfig
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.logging.LogLevel
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.sync.webdav.sync.WebDavColdStartSync
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** 参数错误：HTTP 层转成 400，MCP 层转成 isError content。 */
class ApiException(
    val error: String,
    message: String? = null
) : RuntimeException(message ?: error)

/**
 * Local API 与原生 MCP 共用的业务动作。
 *
 * 两条协议入口（REST 与 JSON-RPC）调的是同一份实现，避免「HTTP 能导入、MCP 导入报错」这种
 * 双份逻辑漂移。返回值一律是已经组装好的 JSON，传输层只负责包 HTTP 状态码 / JSON-RPC envelope。
 */
object ShirohaApiActions {

    fun status(context: Context): JSONObject {
        val active = QuizRepository.activeBank()
        return JSONObject()
            .put("app", "shiroha-quiz")
            .put("version", BuildConfig.VERSION_NAME)
            .put("serverTime", System.currentTimeMillis())
            .put("activeBankId", active?.id ?: JSONObject.NULL)
            .put("activeBankName", active?.name ?: JSONObject.NULL)
            .put("bankCount", QuizRepository.banks.size)
            .put("totalQuestions", QuizRepository.banks.sumOf { it.questions.size })
    }

    /**
     * `GET /api/v1/logs?level=ERROR&limit=100&keyword=mineru`
     *
     * 与 MCP 的 `get_app_logs` 同一份实现，避免「HTTP 能查、MCP 报错」这类漂移。
     */
    fun logs(context: Context, params: Map<String, List<String>>): JSONObject {
        val levelRaw = params["level"]?.firstOrNull().orEmpty().ifBlank { "ALL" }
        val limitRaw = params["limit"]?.firstOrNull()?.toIntOrNull() ?: 100
        val keyword = params["keyword"]?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val level = LogLevel.parse(levelRaw)
        if (!levelRaw.equals("ALL", true) && level == null) {
            throw ApiException("invalid_level", "level 只支持 ALL / ERROR / WARN / INFO")
        }
        val limit = limitRaw.coerceIn(1, McpToolActions.MAX_LOG_LINES)
        val entries = AppLog.entries(context, level, keyword, limit)
        val array = JSONArray()
        entries.forEach { array.put(it.raw) }
        return JSONObject()
            .put("level", levelRaw.uppercase(java.util.Locale.US))
            .put("keyword", keyword ?: JSONObject.NULL)
            .put("limit", limit)
            .put("count", array.length())
            .put("lines", array)
    }

    fun banks(): JSONObject {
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
        return JSONObject().put("banks", array).put("count", array.length())
    }

    /** 接受 `{"name","questions":[...]}` 或整份 JSON 备份。 */
    fun importJson(context: Context, body: String): JSONObject {
        if (body.isBlank()) throw ApiException("empty_body")
        val root = runCatching { JSONObject(body) }.getOrElse {
            val array = runCatching { JSONArray(body) }.getOrNull()
                ?: throw ApiException("invalid_json")
            JSONObject().put("questions", array)
        }
        val beforeIds = QuizRepository.banks.map { it.id }.toSet()
        val message: String
        if (root.has("questions")) {
            val name = root.optString("name").ifBlank { "AI 导入 ${System.currentTimeMillis() / 1000}" }
            val questions = parseQuestions(root.optJSONArray("questions") ?: JSONArray())
            if (questions.isEmpty()) throw ApiException("no_valid_questions")
            QuizRepository.importBank(context, name, questions)
            message = "已导入 ${questions.size} 个题目到「$name」"
        } else {
            message = QuizRepository.importBackupJson(context, body)
        }
        val newBanks = QuizRepository.banks.filterNot { it.id in beforeIds }
        if (newBanks.isEmpty()) throw ApiException("import_failed", message)
        val array = JSONArray()
        newBanks.forEach { bank ->
            array.put(
                JSONObject()
                    .put("id", bank.id)
                    .put("name", bank.name)
                    .put("questionCount", bank.questions.size)
            )
        }
        return JSONObject().put("ok", true).put("message", message).put("banks", array)
    }

    fun installPlugin(context: Context, fileName: String, content: String): JSONObject {
        if (!fileName.endsWith(".js", true) && !fileName.endsWith(".css", true)) {
            throw ApiException("invalid_filename", "只接受 .js / .css")
        }
        if (fileName.contains('/') || fileName.contains('\\') || fileName.length > 128) {
            throw ApiException("invalid_filename")
        }
        if (content.isBlank()) throw ApiException("empty_content")
        if (content.toByteArray(Charsets.UTF_8).size > 256 * 1024) throw ApiException("content_too_large")
        if (VaultWorkspace.treeUri(context) == null) {
            throw ApiException("no_workspace", "请先在 App 内设置工作区")
        }
        val ok = VaultWorkspace.writePluginFile(context, fileName, content.toByteArray(Charsets.UTF_8))
        if (!ok) throw ApiException("write_failed")
        return JSONObject().put("ok", true).put("filename", fileName)
    }

    fun triggerSync(context: Context) {
        val app = context.applicationContext
        android.util.Log.i("ShirohaApi", "WebDAV 同步已排队")
        SyncLauncher.launch(app)
    }

    fun parseQuestions(array: JSONArray): List<Question> {
        val questions = mutableListOf<Question>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val stem = item.optString("question").ifBlank { item.optString("stem") }.trim()
            if (stem.isBlank()) continue
            val options = mutableListOf<Option>()
            item.optJSONArray("options")?.let { optionArray ->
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
                id = item.optString("id").ifBlank { "api_${System.currentTimeMillis()}_$index" },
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
}

/** 同步协程的持有者：HTTP 请求线程不等待，真正工作交给 IO 调度器。 */
internal object SyncLauncher {
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    fun launch(context: Context) {
        scope.launch { runCatching { WebDavColdStartSync.syncNow(context) } }
    }
}