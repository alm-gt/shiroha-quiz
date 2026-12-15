package com.yiqiu.shirohaquiz.core.logging

import android.content.Context
import com.yiqiu.shirohaquiz.core.vault.WorkspaceFs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Round 12.1：日志导出到工作区。失败必须给出可读错误，而不是抛栈把界面打崩。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LogExportTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private class MemoryFs(private val writable: Boolean = true) : WorkspaceFs {
        val files = linkedMapOf<String, ByteArray>()
        override fun listFiles(dir: String): List<WorkspaceFs.FileEntry> = emptyList()
        override fun read(path: String): ByteArray? = files[path]
        override fun write(path: String, bytes: ByteArray): Boolean {
            if (!writable) return false
            files[path] = bytes
            return true
        }
    }

    @Before
    fun setUp() {
        LogWriter.resetForTest()
        LogWriter.init(context)
        AppLog.clear(context)
        LogWriter.awaitIdleForTest()
        AppLog.e("MinerU", "导出前的错误日志")
        LogWriter.awaitIdleForTest()
    }

    @After
    fun tearDown() {
        LogWriter.awaitIdleForTest()
        LogWriter.resetForTest()
    }

    @Test
    fun writesIntoWorkspaceLogsFolder() {
        val fs = MemoryFs()
        val path = AppLog.exportToWorkspace(context, fs, at = 1_700_000_000_000L)
        assertTrue(path.startsWith("logs/"))
        assertTrue(path.endsWith(".log"))
        val content = String(fs.files.getValue(path))
        assertTrue("导出的内容应包含刚才的错误日志", content.contains("导出前的错误日志"))
    }

    @Test
    fun failingWriteGivesReadableErrorInsteadOfCrashing() {
        val fs = MemoryFs(writable = false)
        val error = runCatching { AppLog.exportToWorkspace(context, fs) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error!!.message!!.contains("写入工作区失败"))
        assertTrue(fs.files.isEmpty())
    }

    @Test
    fun emptyLogsAreRejectedReadably() {
        AppLog.clear(context)
        LogWriter.awaitIdleForTest()
        val error = runCatching { AppLog.exportToWorkspace(context, MemoryFs()) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error!!.message!!.contains("没有可导出的日志"))
    }
}
