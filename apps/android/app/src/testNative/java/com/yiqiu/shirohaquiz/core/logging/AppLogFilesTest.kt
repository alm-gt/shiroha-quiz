package com.yiqiu.shirohaquiz.core.logging

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Round 12.1：日志落盘、轮转与崩溃黑匣子。
 *
 * 这些用例都在验证「出问题时能不能拿到现场」：日期文件存在、堆栈在、凭据不在、
 * 旧文件会被清掉、单文件不会无限膨胀。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLogFilesTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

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

    private fun dir(): File = LogWriter.logDir(context)

    @Test
    fun writesIntoDatedFile() {
        AppLog.i("Test", "普通一行日志")
        LogWriter.awaitIdleForTest()
        val files = LogWriter.filesIn(dir())
        assertEquals(1, files.size)
        assertTrue(files.first().name.matches(Regex("app-\\d{4}-\\d{2}-\\d{2}\\.log")))
        assertTrue(files.first().readText().contains("普通一行日志"))
    }

    @Test
    fun crashIsWrittenSynchronouslyWithStackAndWithoutSecrets() {
        val throwable = IllegalStateException(
            "boom token=sk-live-123456 password=hunter2 Authorization: Bearer abcdef123456 " +
                "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3ODkwIn0.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c"
        )
        CrashHandler.recordCrash(context, Thread.currentThread(), throwable)

        val logFile = LogWriter.filesIn(dir()).last()
        val text = logFile.readText()
        assertTrue("必须含崩溃标记", text.contains("未捕获异常"))
        assertTrue("必须含异常类型", text.contains("IllegalStateException"))
        assertTrue("必须含堆栈帧", text.contains("crashIsWrittenSynchronouslyWithStackAndWithoutSecrets"))
        assertTrue("必须含设备信息", text.contains("设备："))
        assertFalse("不能泄漏明文 token", text.contains("sk-live-123456"))
        assertFalse("不能泄漏密码", text.contains("hunter2"))
        assertFalse("不能泄漏 bearer", text.contains("abcdef123456"))
        assertFalse("不能泄漏 JWT", text.contains("SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV"))
        assertTrue("凭据位置应打成 ***", text.contains("***"))

        val marker = AppLog.lastCrash(context)
        assertNotNull("下次启动要能看到崩溃提示", marker)
        assertTrue(marker!!.contains("IllegalStateException"))
        AppLog.clearLastCrash(context)
        assertTrue(AppLog.lastCrash(context) == null)
    }

    @Test
    fun singleFileRotatesAfterTwoMegabytes() {
        repeat(3) {
            LogWriter.appendCrashBlock("rotate-" + "x".repeat(900_000))
        }
        val files = LogWriter.filesIn(dir())
        assertTrue("超过 2MB 必须滚动到第二个文件，实际 ${files.map { it.name }}", files.size >= 2)
        assertTrue(files.all { it.length() <= LogWriter.MAX_FILE_BYTES })
        assertTrue(files.last().name.contains("-2") || files.last().name.contains("-3"))
    }

    @Test
    fun cleanupDropsFilesOlderThanSevenDays() {
        val old = File(dir(), "app-2020-01-01.log").apply { writeText("old\n") }
        val recent = File(dir(), "app-2099-12-31.log").apply { writeText("recent\n") }
        assertTrue(old.isFile && recent.isFile)
        LogWriter.cleanup(dir())
        assertFalse("7 天前的日志必须删掉", old.exists())
        assertTrue("未来/近期日志保留", recent.exists())
    }

    @Test
    fun cleanupDropsOldestUntilUnderTenMegabytes() {
        val names = listOf("app-2026-12-10.log", "app-2026-12-11.log", "app-2026-12-12.log", "app-2026-12-13.log")
        names.forEach { name ->
            File(dir(), name).writeBytes(ByteArray(4 * 1024 * 1024) { 'a'.code.toByte() })
        }
        LogWriter.cleanup(dir())
        val remaining = LogWriter.filesIn(dir())
        val total = remaining.sumOf { it.length() }
        assertTrue("总量必须回到 10MB 内，实际 $total", total <= LogWriter.MAX_TOTAL_BYTES)
        assertTrue("至少保留最新一份", remaining.isNotEmpty())
        assertFalse("最旧的要被删掉", remaining.any { it.name == names.first() })
        assertTrue("最新的要保留", remaining.any { it.name == names.last() })
    }

    @Test
    fun redactionKeepsOrdinaryText() {
        val text = "题库「数学」共 15 题，耗时 12 秒"
        assertEquals(text, LogRedaction.redact(text))
    }
}
