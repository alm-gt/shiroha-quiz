package com.yiqiu.shirohaquiz.api

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Round 11：工具目录本身的质量。
 *
 * 模型是照着 description 决定调不调工具的，所以标签与 Plan Mode 引导必须真的存在于 schema 里，
 * 不能只写在报告里。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpToolsCatalogTest {

    // org.json 在 Robolectric 之外是空壳，所以必须在运行时取目录
    private val tools: List<JSONObject> by lazy {
        val catalog = McpProtocol.tools()
        (0 until catalog.length()).map { catalog.getJSONObject(it) }
    }

    @Test
    fun exposesAllToolsWithUniqueNames() {
        // Round 11 从 4 个扩到 16，Round 12 加两个 Anki 工具，Round 12.1 加 get_app_logs
        assertEquals(19, tools.size)
        assertEquals(tools.size, tools.map { it.getString("name") }.toSet().size)
    }

    @Test
    fun everyToolIsTaggedAndHasObjectSchema() {
        tools.forEach { tool ->
            val description = tool.getString("description")
            assertTrue(
                "缺少分组标签：${tool.getString("name")}",
                listOf("[Read]", "[Write]", "[Batch]", "[Files]").any { description.startsWith(it) }
            )
            val schema = tool.getJSONObject("inputSchema")
            assertEquals("object", schema.getString("type"))
            assertTrue(schema.has("properties"))
        }
    }

    @Test
    fun batchToolsTeachDryRunFirst() {
        val batchUpdate = tools.first { it.getString("name") == "batch_update_questions" }
        val description = batchUpdate.getString("description")
        assertTrue(description.contains("dryRun=true"))
        assertTrue(description.contains("dryRun=false"))

        val props = batchUpdate.getJSONObject("inputSchema").getJSONObject("properties")
        assertTrue("dryRun 必须出现在 schema 里", props.has("dryRun"))
    }

    @Test
    fun destructiveToolsExposeConfirmFlag() {
        listOf("delete_question", "batch_delete_questions", "write_workspace_file").forEach { name ->
            val tool = tools.first { it.getString("name") == name }
            assertTrue(
                "$name 必须暴露 confirm",
                tool.getJSONObject("inputSchema").getJSONObject("properties").has("confirm")
            )
        }
    }

    @Test
    fun requiredFieldsMatchActionExpectations() {
        val getQuestion = tools.first { it.getString("name") == "get_question" }
        assertEquals(
            "questionId",
            getQuestion.getJSONObject("inputSchema").getJSONArray("required").getString(0)
        )
        val search = tools.first { it.getString("name") == "search_questions" }
        assertEquals(
            "keyword",
            search.getJSONObject("inputSchema").getJSONArray("required").getString(0)
        )
        // 列表类工具没有任何必填项：不传 bankId 就用当前题库
        val list = tools.first { it.getString("name") == "list_questions" }
        assertTrue(!list.getJSONObject("inputSchema").has("required"))
    }

    @Test
    fun toolsCallRoutesUnknownNameToError() {
        val response = McpProtocol.handle(
            org.robolectric.RuntimeEnvironment.getApplication(),
            JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", 9)
                .put("method", "tools/call")
                .put(
                    "params",
                    JSONObject().put("name", "no_such_tool").put("arguments", JSONObject())
                )
        )
        val result = response!!.getJSONObject("result")
        assertTrue(result.getBoolean("isError"))
        assertTrue(result.getJSONArray("content").getJSONObject(0).getString("text").contains("unknown_tool"))
    }
}
