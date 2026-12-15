package com.yiqiu.shirohaquiz.core.logging

import android.content.Context
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 12.3：`AppLog.flush()` 必须把已排队日志真正刷到磁盘。
 *
 * 场景：识别失败 → 记 ERROR → 用户直接杀掉进程。没有 flush 时日志可能还在内存队列里，
 * 重启后翻开 `app-YYYY-MM-DD.log` 只有半截现场。这里不调用测试专用的 `awaitIdleForTest`，
 * 只用公开的 `flush()`，与业务代码走的路径一致。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLogFlushTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        LogWriter.resetForTest()
        LogWriter.init(context)
        AppLog.clear(context)
    }

    @After
    fun tearDown() {
        LogWriter.resetForTest()
    }

    @Test
    fun flushWritesQueuedErrorToDiskWithoutWaiting() {
        AppLog.e("OcrBatch", "识别失败 a.pdf：Missing closing bracket", IllegalStateException("boom"))
        AppLog.flush()

        val raw = AppLog.rawText(context)
        assertTrue("flush 后磁盘上必须有这行 ERROR", raw.contains("E/OcrBatch: 识别失败 a.pdf"))
        assertTrue("堆栈必须一起落盘", raw.contains("java.lang.IllegalStateException: boom"))
    }

    @Test
    fun flushIsNoOpBeforeInit() {
        LogWriter.resetForTest() // dir = null
        AppLog.flush()
        // 不抛异常即可；再 init 后仍能正常写
        LogWriter.init(context)
        AppLog.i("OcrBatch", "after re-init")
        AppLog.flush()
        assertTrue(AppLog.rawText(context).contains("after re-init"))
    }

    @Test
    fun flushReturnsEvenWhenQueueFloods() {
        repeat(3_000) { AppLog.d("Flood", "line $it") }
        val start = System.currentTimeMillis()
        AppLog.flush()
        val cost = System.currentTimeMillis() - start
        assertTrue("flush 必须有超时上界，实际耗时 ${cost}ms", cost < 3_000)
        assertFalse("日志目录仍应存在", LogWriter.dirOrNull() == null)
    }
}
