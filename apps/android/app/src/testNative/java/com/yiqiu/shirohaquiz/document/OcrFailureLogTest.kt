package com.yiqiu.shirohaquiz.document

import android.content.Context
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.logging.LogLevel
import com.yiqiu.shirohaquiz.core.logging.LogWriter
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 12.1：识别失败必须留下 ERROR 日志。
 *
 * 这里不去真的连 MinerU（没有网络也没有 Token），而是用队列注入一个抛出
 * [MinerUException] 的 runner——失败路径与真实链路完全一致：同一处 catch 打日志。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrFailureLogTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun task(name: String) = OcrBatchTask(
        id = name,
        uri = android.net.Uri.parse("content://test/$name"),
        fileName = name,
        sizeBytes = 1024L,
        pageCount = 1,
        status = OcrTaskStatus.PENDING
    )

    @Before
    fun setUp() {
        LogWriter.resetForTest()
        LogWriter.init(context)
        AppLog.clear(context)
        LogWriter.awaitIdleForTest()
    }

    @After
    fun tearDown() {
        LogWriter.awaitIdleForTest()
        LogWriter.resetForTest()
    }

    @Test
    fun failingFileProducesErrorLogAndDoesNotBlockNext() = runBlocking {
        val attempted = mutableListOf<String>()
        val queue = OcrBatchQueue { current, _, _, _ ->
            attempted += current.fileName
            if (current.fileName == "坏文件.pdf") {
                throw MinerUException("MinerU Token 无效或无权限（HTTP 401）：token=secret-abc")
            }
            "# 结果 ${current.fileName}"
        }
        queue.add(listOf(task("坏文件.pdf"), task("好文件.docx")))
        val summary = queue.runAll(MinerUSettings(), token = "manual-token")
        assertEquals(1, summary.succeeded)
        assertEquals(1, summary.failed)
        assertEquals(listOf("坏文件.pdf", "好文件.docx"), attempted)
        LogWriter.awaitIdleForTest()

        val errors = AppLog.entries(context, LogLevel.ERROR, keyword = "坏文件")
        assertTrue("失败文件必须留下 ERROR 日志", errors.isNotEmpty())
        val line = errors.last().raw
        assertTrue(line.contains("识别失败"))
        assertTrue("token 必须脱敏", line.contains("***"))
        assertTrue(!line.contains("secret-abc"))

        val success = AppLog.entries(context, LogLevel.INFO, keyword = "好文件")
        assertTrue("成功也要有 INFO", success.any { it.raw.contains("识别完成") })
    }

    @Test
    fun failureIsFlushedToDiskBeforeReturning() = runBlocking {
        val queue = OcrBatchQueue { _, _, _, _ -> throw MinerUException("Missing closing bracket in character class") }
        queue.add(listOf(task("flush.pdf")))
        val summary = queue.runAll(MinerUSettings(), token = "")
        assertEquals(1, summary.failed)
        // 注意：这里**不**调用 awaitIdleForTest，只依赖失败路径里的 AppLog.flush()
        val raw = File(context.filesDir, "logs").listFiles()
            ?.filter { it.name.startsWith("app-") && it.name.endsWith(".log") }
            ?.joinToString("\n") { it.readText(Charsets.UTF_8) }
            .orEmpty()
        assertTrue("失败后必须已经落盘（flush），实际：$raw", raw.contains("识别失败 flush.pdf"))
        assertTrue("堆栈也要落盘", raw.contains("Missing closing bracket"))
    }

    @Test
    fun cancelLeavesWarnLog() = runBlocking {
        val queue = OcrBatchQueue { _, _, _, _ -> throw kotlinx.coroutines.CancellationException("用户取消") }
        queue.add(listOf(task("cancel.pdf")))
        runCatching { queue.runAll(MinerUSettings(), token = "") }
        LogWriter.awaitIdleForTest()
        val warns = AppLog.entries(context, LogLevel.WARN, keyword = "cancel.pdf")
        assertTrue(warns.any { it.raw.contains("识别被取消") })
    }
}
