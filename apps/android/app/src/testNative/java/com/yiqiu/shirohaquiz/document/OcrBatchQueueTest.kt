package com.yiqiu.shirohaquiz.document

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Round 12：MinerU 批量队列。
 *
 * 用假 runner 跑真实状态机，验证四件事：串行、失败隔离、取消、重试。
 * 网络层不参与，所以这些断言在任何机器上都能稳定复现。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrBatchQueueTest {

    private fun task(name: String, id: String = name) = OcrBatchTask(
        id = id,
        uri = Uri.parse("content://test/$id"),
        fileName = name,
        sizeBytes = 1_024
    )

    private fun settings(mode: MinerUMode = MinerUMode.FREE, range: String = "") =
        MinerUSettings(mode = mode, pageRange = range)

    @Test
    fun runsSeriallyAndKeepsOrder() = runBlocking {
        val calls = mutableListOf<String>()
        var concurrent = 0
        var maxConcurrent = 0
        val queue = OcrBatchQueue { task, _, _, onPhase ->
            concurrent++
            maxConcurrent = maxOf(maxConcurrent, concurrent)
            calls += task.fileName
            onPhase(OcrTaskStatus.UPLOADING, 0.3f)
            onPhase(OcrTaskStatus.PARSING, 0.8f)
            concurrent--
            "# ${task.fileName}"
        }
        queue.add(listOf(task("a.pdf"), task("b.docx"), task("c.png")))
        val summary = queue.runAll(settings(), "")

        assertEquals(listOf("a.pdf", "b.docx", "c.png"), calls)
        assertEquals("一次只能有一个文件在跑", 1, maxConcurrent)
        assertEquals(3, summary.succeeded)
        assertTrue(queue.tasks.all { it.status == OcrTaskStatus.SUCCESS })
        assertEquals("# b.docx", queue.tasks[1].resultMarkdown)
        assertEquals(1f, queue.tasks[0].progress)
    }

    @Test
    fun singleFailureDoesNotBlockTheRest() = runBlocking {
        val queue = OcrBatchQueue { task, _, _, _ ->
            if (task.fileName == "bad.pdf") throw IllegalMessage("Token 已过期")
            "ok-${task.fileName}"
        }
        queue.add(listOf(task("good1.pdf"), task("bad.pdf"), task("good2.pdf")))
        val summary = queue.runAll(settings(MinerUMode.PRECISE), "token")

        assertEquals(2, summary.succeeded)
        assertEquals(1, summary.failed)
        val statuses = queue.tasks.map { it.status }
        assertEquals(
            listOf(OcrTaskStatus.SUCCESS, OcrTaskStatus.FAILED, OcrTaskStatus.SUCCESS),
            statuses
        )
        assertEquals("Token 已过期", queue.tasks[1].errorMessage)
    }

    @Test
    fun cancelBeforeRunMarksEverythingCancelled() = runBlocking {
        val queue = OcrBatchQueue { _, _, _, _ -> error("不应被调用") }
        queue.add(listOf(task("a.pdf"), task("b.pdf")))
        queue.cancelAll()
        val summary = queue.runAll(settings(), "")
        assertEquals(0, summary.succeeded)
        assertEquals(2, summary.cancelled)
        assertTrue(queue.tasks.none { it.status == OcrTaskStatus.PENDING })
    }

    @Test
    fun cancellingMidwayStopsRemaining() = runBlocking {
        val queue = OcrBatchQueue { task, _, _, _ ->
            if (task.fileName == "a.pdf") throw CancellationException("user cancelled")
            "ok"
        }
        queue.add(listOf(task("a.pdf"), task("b.pdf"), task("c.pdf")))
        var caught = false
        try {
            queue.runAll(settings(), "")
        } catch (_: CancellationException) {
            caught = true
        }
        assertTrue(caught)
        assertEquals(OcrTaskStatus.CANCELLED, queue.tasks[0].status)
        assertTrue("未开始的任务也应落到 CANCELLED", queue.tasks.drop(1).all { it.status == OcrTaskStatus.CANCELLED })
    }

    @Test
    fun retryPutsFailedItemBackInQueue() = runBlocking {
        var failFirst = true
        val queue = OcrBatchQueue { task, _, _, _ ->
            if (failFirst) throw IllegalMessage("网络异常")
            "ok"
        }
        queue.add(listOf(task("a.pdf")))
        queue.runAll(settings(), "")
        assertEquals(OcrTaskStatus.FAILED, queue.tasks[0].status)
        assertNull(queue.tasks[0].resultMarkdown)

        failFirst = false
        queue.retry("a.pdf")
        assertEquals(OcrTaskStatus.PENDING, queue.tasks[0].status)
        assertNull(queue.tasks[0].errorMessage)

        val summary = queue.runAll(settings(), "")
        assertEquals(1, summary.succeeded)
        assertNotNull(queue.tasks[0].resultMarkdown)
    }

    @Test
    fun preflightRejectsUnsupportedOversizeAndTooManyPages() {
        assertTrue(
            OcrFileSupport.limitError(MinerUMode.FREE, "a.txt", 10, 1, false)!!.contains("不支持的格式")
        )
        assertTrue(
            OcrFileSupport.limitError(MinerUMode.FREE, "a.pdf", 11_000_000, 1, false)!!.contains("10MB")
        )
        assertTrue(
            OcrFileSupport.limitError(MinerUMode.FREE, "a.pdf", 1_000, 21, false)!!.contains("20 页")
        )
        // 填了页码范围就交给范围控制，不再因整份文件页数多而拒绝
        assertNull(OcrFileSupport.limitError(MinerUMode.FREE, "a.pdf", 1_000, 21, true))
        assertNull(OcrFileSupport.limitError(MinerUMode.PRECISE, "a.pptx", 120_000_000, 150, false))
    }

    @Test
    fun fileSupportCoversTheWholeMineruList() {
        listOf("a.pdf", "b.doc", "c.docx", "d.ppt", "e.pptx", "f.xls", "g.xlsx", "h.csv",
            "i.png", "j.jpg", "k.jpeg", "l.webp", "m.gif", "n.bmp").forEach { name ->
            assertTrue("$name 应被支持", OcrFileSupport.isSupported(name))
        }
        assertTrue(!OcrFileSupport.isSupported("x.exe"))
        // file_type 必须按扩展名走，不能写死 pdf
        assertEquals("docx", OcrFileSupport.fileTypeOf("习题.docx"))
        assertEquals("png", OcrFileSupport.fileTypeOf("截图.PNG"))
        assertEquals("jpg", OcrFileSupport.fileTypeOf("photo.jpeg"))
    }

    @Test
    fun interruptedTasksReturnToPendingAfterRestore() {
        val queue = OcrBatchQueue { _, _, _, _ -> "ok" }
        queue.add(
            listOf(
                task("a.pdf").copy(status = OcrTaskStatus.UPLOADING, progress = 0.4f),
                task("b.pdf").copy(status = OcrTaskStatus.SUCCESS, resultMarkdown = "x")
            )
        )
        queue.resetInterrupted()
        assertEquals(OcrTaskStatus.PENDING, queue.tasks[0].status)
        assertEquals(OcrTaskStatus.SUCCESS, queue.tasks[1].status)
        assertTrue(queue.tasks[0].errorMessage!!.contains("中断"))
    }

    @Test
    fun removeAndClearFinishedOnlyTouchIntendedRows() {
        val queue = OcrBatchQueue { _, _, _, _ -> "ok" }
        queue.add(listOf(task("a.pdf"), task("b.pdf"), task("c.pdf")))
        queue.remove("b.pdf")
        assertEquals(listOf("a.pdf", "c.pdf"), queue.tasks.map { it.fileName })

        queue.add(listOf(task("d.pdf").copy(status = OcrTaskStatus.SUCCESS)))
        queue.clearFinished()
        assertEquals(listOf("a.pdf", "c.pdf"), queue.tasks.map { it.fileName })
    }

    private class IllegalMessage(message: String) : Exception(message)
}
