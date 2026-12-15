package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.logging.AppLog
import org.json.JSONArray
import org.json.JSONObject

/**
 * 原生 MCP（Model Context Protocol）的最小实现：initialize / tools/list / tools/call。
 *
 * 只做 MCP 的 tools 能力，不实现 prompts / resources / sampling——题库 App 的对外语义就是「工具」，
 * 多出来的能力只会让客户端在错误的假设上调用。
 * 传输层（SSE + JSON-RPC）在 [LocalApiServer] 的 `/mcp` 路由里。
 */
object McpProtocol {

    const val PROTOCOL_VERSION = "2024-11-05"
    const val SERVER_NAME = "shiroha-quiz"
    const val SERVER_VERSION = "1.0.0"

    /** 返回 null 表示这条消息是 notification，不需要回包。 */
    fun handle(context: Context, request: JSONObject): JSONObject? {
        val id = request.opt("id")
        val method = request.optString("method")
        val isNotification = id == null || id == JSONObject.NULL

        if (isNotification) {
            // notifications/initialized、notifications/cancelled 等全部静默接受
            return null
        }

        return try {
            val result = when (method) {
                "initialize" -> initialize()
                "ping" -> JSONObject()
                "tools/list" -> JSONObject().put("tools", tools())
                "tools/call" -> callTool(context, request.optJSONObject("params") ?: JSONObject())
                else -> return error(id, -32601, "Method not found: $method")
            }
            JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result)
        } catch (error: ApiException) {
            JSONObject().put("jsonrpc", "2.0").put("id", id)
                .put(
                    "error",
                    JSONObject().put("code", -32602)
                        .put("message", error.message ?: error.error)
                        .put("data", JSONObject().put("error", error.error))
                )
        } catch (error: Throwable) {
            error(id, -32603, error.message ?: error::class.simpleName.orEmpty())
        }
    }

    private fun initialize(): JSONObject = JSONObject()
        .put("protocolVersion", PROTOCOL_VERSION)
        .put(
            "capabilities",
            JSONObject().put("tools", JSONObject().put("listChanged", false))
        )
        .put(
            "serverInfo",
            JSONObject().put("name", SERVER_NAME).put("version", SERVER_VERSION)
        )
        .put(
            "instructions",
            "Shiroha Quiz 题库控制接口。只读工具可直接调用；写/删必须 confirm=true 或 dryRun=false；" +
                "批量修改请先 dryRun=true 预览给用户确认。题干与解析返回原始 LaTeX 源码。"
        )

    /** 工具清单统一由 [McpToolCatalog] 提供（含 [Read]/[Write]/[Batch]/[Files] 分组标签）。 */
    fun tools(): JSONArray = McpToolCatalog.tools()

    private fun callTool(context: Context, params: JSONObject): JSONObject {
        val name = params.optString("name")
        val arguments = params.optJSONObject("arguments") ?: JSONObject()
        return try {
            // 瞬时 IO（数据库锁冲突、SAF provider 抖动）重试一次再报错
            val payload = McpToolActions.retryOnce { dispatch(context, name, arguments) }
            toolResult(payload.toString(2), isError = false)
        } catch (error: ApiException) {
            toolResult(
                JSONObject()
                    .put("error", error.error)
                    .put("message", error.message ?: error.error)
                    .toString(2),
                isError = true
            )
        } catch (error: Throwable) {
            AppLog.e("MCP", "工具 $name 执行异常", error)
            toolResult(error.message ?: "执行失败", isError = true)
        }
    }

    private fun dispatch(context: Context, name: String, arguments: JSONObject): JSONObject =
        when (name) {
            // 只读
            "list_questions" -> McpToolActions.listQuestions(context, arguments)
            "get_question" -> McpToolActions.getQuestion(context, arguments)
            "search_questions" -> McpToolActions.searchQuestions(context, arguments)
            "get_study_stats" -> McpToolActions.getStudyStats(context, arguments)
            "get_status" -> ShirohaApiActions.status(context)
            // 日志（Round 12.1）
            "get_app_logs" -> McpToolActions.getAppLogs(context, arguments)
            // 写
            "update_question" -> McpToolActions.updateQuestion(context, arguments)
            "add_question" -> McpToolActions.addQuestion(context, arguments)
            "delete_question" -> McpToolActions.deleteQuestion(context, arguments)
            "import_questions" -> ShirohaApiActions.importJson(
                context,
                JSONObject()
                    .put("name", arguments.optString("name"))
                    .put("questions", arguments.optJSONArray("questions") ?: JSONArray())
                    .toString()
            )
            "trigger_sync" -> {
                ShirohaApiActions.triggerSync(context)
                JSONObject().put("ok", true).put("accepted", true).put("message", "已触发 WebDAV 差分同步")
            }
            "install_plugin" -> ShirohaApiActions.installPlugin(
                context,
                arguments.optString("filename"),
                arguments.optString("content")
            )
            // 批处理
            "batch_update_questions" -> McpToolActions.batchUpdateQuestions(context, arguments)
            "batch_delete_questions" -> McpToolActions.batchDeleteQuestions(context, arguments)
            // 工作区
            "list_workspace_files" -> McpToolActions.listWorkspaceFiles(context, arguments)
            "read_workspace_file" -> McpToolActions.readWorkspaceFile(context, arguments)
            "write_workspace_file" -> McpToolActions.writeWorkspaceFile(context, arguments)
            // Anki
            "import_anki_deck" -> McpToolActions.importAnkiDeck(context, arguments)
            "export_anki_deck" -> McpToolActions.exportAnkiDeck(context, arguments)
            else -> {
                AppLog.w("MCP", "调用未知工具：$name")
                throw ApiException("unknown_tool", "未知工具：$name")
            }
        }

    private fun toolResult(text: String, isError: Boolean): JSONObject = JSONObject()
        .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", text)))
        .put("isError", isError)

    private fun error(id: Any?, code: Int, message: String): JSONObject = JSONObject()
        .put("jsonrpc", "2.0")
        .put("id", id)
        .put("error", JSONObject().put("code", code).put("message", message))
}
