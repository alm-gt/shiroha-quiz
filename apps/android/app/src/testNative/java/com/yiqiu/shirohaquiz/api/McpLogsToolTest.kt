package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.logging.LogWriter
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Round 12.1：MCP `get_app_logs` 与 REST `/api/v1/logs` 共用同一份过滤逻辑。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpLogsToolTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        LogWriter.resetForTest()
        LogWriter.init(context)
        AppLog.clear(context)
        LogWriter.awaitIdleForTest()
        AppLog.i("Test", "info 正常启动")
        AppLog.w("Test", "warn 网络抖动")
        AppLog.e("Test", "error MinerU 识别失败")
        AppLog.e("Test", "error 数据库写入失败 token=abcdef123456")
        LogWriter.awaitIdleForTest()
    }

    @After
    fun tearDown() {
        LogWriter.awaitIdleForTest()
        LogWriter.resetForTest()
    }

    @Test
    fun returnsAllByDefault() {
        val reply = McpToolActions.getAppLogs(context, JSONObject())
        assertEquals(4, reply.getInt("count"))
        assertEquals(4, reply.getJSONArray("lines").length())
        assertTrue(reply.getString("level") == "ALL")
        assertEquals(100, reply.getInt("limit"))
    }

    @Test
    fun filtersByLevel() {
        val errors = McpToolActions.getAppLogs(context, JSONObject().put("level", "ERROR"))
        assertEquals(2, errors.getInt("count"))
        val warns = McpToolActions.getAppLogs(context, JSONObject().put("level", "WARN"))
        assertEquals("WARN 应包含 ERROR", 3, warns.getInt("count"))
        val infos = McpToolActions.getAppLogs(context, JSONObject().put("level", "INFO"))
        assertEquals(4, infos.getInt("count"))
    }

    @Test
    fun filtersByKeywordCaseInsensitiveAndRewritesTokens() {
        val reply = McpToolActions.getAppLogs(context, JSONObject().put("keyword", "mineru"))
        assertEquals(1, reply.getInt("count"))
        val line = reply.getJSONArray("lines").getString(0)
        assertTrue(line.contains("MinerU"))

        val secret = McpToolActions.getAppLogs(context, JSONObject().put("keyword", "数据库"))
        val secretLine = secret.getJSONArray("lines").getString(0)
        assertTrue("返回给模型前必须脱敏", secretLine.contains("***"))
        assertTrue(!secretLine.contains("abcdef123456"))
    }

    @Test
    fun limitIsClampedToFiveHundred() {
        repeat(30) { AppLog.i("Bulk", "bulk-$it") }
        LogWriter.awaitIdleForTest()
        val reply = McpToolActions.getAppLogs(context, JSONObject().put("limit", 9999))
        assertEquals(McpToolActions.MAX_LOG_LINES, reply.getInt("limit"))
        assertTrue(reply.getInt("count") <= McpToolActions.MAX_LOG_LINES)
        val tiny = McpToolActions.getAppLogs(context, JSONObject().put("limit", 2))
        assertEquals(2, tiny.getInt("count"))
    }

    @Test
    fun rejectsUnknownLevelReadably() {
        val error = runCatching {
            McpToolActions.getAppLogs(context, JSONObject().put("level", "TRACE"))
        }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("invalid_level", (error as ApiException).error)
    }

    @Test
    fun restActionUsesSameFilter() {
        val reply = ShirohaApiActions.logs(context, mapOf("level" to listOf("ERROR"), "limit" to listOf("5")))
        assertEquals(2, reply.getInt("count"))
        assertEquals(5, reply.getInt("limit"))
    }
}
