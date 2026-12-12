package com.yiqiu.shirohaquiz.api

import android.content.Context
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
    private const val SERVER_NAME = "shiroha-quiz"
    private const val SERVER_VERSION = "1.0.0"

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
            "Shiroha Quiz 题库控制接口：可导入题目、触发 WebDAV 同步、安装插件、查询状态。"
        )

    fun tools(): JSONArray {
        val array = JSONArray()
        array.put(
            JSONObject()
                .put("name", "import_questions")
                .put("description", "把一组题目导入 Shiroha Quiz，新建一个题库")
                .put(
                    "inputSchema",
                    JSONObject()
                        .put("type", "object")
                        .put(
                            "properties",
                            JSONObject()
                                .put("name", JSONObject().put("type", "string").put("description", "题库名称"))
                                .put(
                                    "questions",
                                    JSONObject()
                                        .put("type", "array")
                                        .put("description", "题目数组，至少包含 question 与 answer")
                                        .put(
                                            "items",
                                            JSONObject()
                                                .put("type", "object")
                                                .put(
                                                    "properties",
                                                    JSONObject()
                                                        .put("question", JSONObject().put("type", "string"))
                                                        .put(
                                                            "options",
                                                            JSONObject().put("type", "array").put(
                                                                "items",
                                                                JSONObject().put("type", "object")
                                                                    .put("properties", JSONObject()
                                                                        .put("key", JSONObject().put("type", "string"))
                                                                        .put("text", JSONObject().put("type", "string")))
                                                            )
                                                        )
                                                        .put("answer", JSONObject().put("type", "array")
                                                            .put("items", JSONObject().put("type", "string")))
                                                        .put("analysis", JSONObject().put("type", "string"))
                                                        .put("type", JSONObject().put("type", "string"))
                                                )
                                                .put("required", JSONArray().put("question").put("answer"))
                                        )
                                )
                        )
                        .put("required", JSONArray().put("name").put("questions"))
                )
        )
        array.put(
            JSONObject()
                .put("name", "trigger_sync")
                .put("description", "触发一次 WebDAV 差分同步（异步执行）")
                .put("inputSchema", JSONObject().put("type", "object").put("properties", JSONObject()))
        )
        array.put(
            JSONObject()
                .put("name", "install_plugin")
                .put("description", "往工作区 plugins/ 写入一个 .js / .css 插件，上层限制 256 KB")
                .put(
                    "inputSchema",
                    JSONObject()
                        .put("type", "object")
                        .put(
                            "properties",
                            JSONObject()
                                .put("filename", JSONObject().put("type", "string"))
                                .put("content", JSONObject().put("type", "string"))
                        )
                        .put("required", JSONArray().put("filename").put("content"))
                )
        )
        array.put(
            JSONObject()
                .put("name", "get_status")
                .put("description", "查看活跃题库、题库数量与总题量")
                .put("inputSchema", JSONObject().put("type", "object").put("properties", JSONObject()))
        )
        return array
    }

    private fun callTool(context: Context, params: JSONObject): JSONObject {
        val name = params.optString("name")
        val arguments = params.optJSONObject("arguments") ?: JSONObject()
        return try {
            val payload = when (name) {
                "import_questions" -> {
                    val request = JSONObject()
                        .put("name", arguments.optString("name"))
                        .put("questions", arguments.optJSONArray("questions") ?: JSONArray())
                    ShirohaApiActions.importJson(context, request.toString())
                }
                "trigger_sync" -> {
                    ShirohaApiActions.triggerSync(context)
                    JSONObject().put("ok", true).put("accepted", true).put("message", "已触发 WebDAV 差分同步")
                }
                "install_plugin" -> ShirohaApiActions.installPlugin(
                    context,
                    arguments.optString("filename"),
                    arguments.optString("content")
                )
                "get_status" -> ShirohaApiActions.status(context)
                else -> return toolResult("未知工具：$name", isError = true)
            }
            toolResult(payload.toString(2), isError = false)
        } catch (error: ApiException) {
            toolResult(error.message ?: error.error, isError = true)
        } catch (error: Throwable) {
            toolResult(error.message ?: "执行失败", isError = true)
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
