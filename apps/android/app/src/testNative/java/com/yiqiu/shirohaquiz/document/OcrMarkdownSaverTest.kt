package com.yiqiu.shirohaquiz.document

import android.content.Context
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.core.vault.WorkspaceFs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 12：识别结果落盘。
 *
 * 关注点不是「写进去了」，而是「多个文件互相不覆盖」「没工作区时明确拒绝」
 * 以及「文件名里的非法字符被清掉」——这三件事坏掉任何一个，用户都会直接丢数据。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrMarkdownSaverTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private class MemoryFs : WorkspaceFs {
        val files = linkedMapOf<String, ByteArray>()

        override fun listFiles(dir: String): List<WorkspaceFs.FileEntry> =
            files.keys.filter { it.startsWith("$dir/") && !it.removePrefix("$dir/").contains('/') }
                .map {
                    WorkspaceFs.FileEntry(
                        name = it.substringAfterLast('/'),
                        path = it,
                        lastModified = 0L,
                        size = files[it]?.size?.toLong() ?: 0L
                    )
                }

        override fun read(path: String): ByteArray? = files[path]

        override fun write(path: String, bytes: ByteArray): Boolean {
            files[path] = bytes
            return true
        }
    }

    private lateinit var fs: MemoryFs

    @Before
    fun setUp() {
        fs = MemoryFs()
        VaultWorkspace.testFs = fs
    }

    @After
    fun tearDown() {
        VaultWorkspace.testFs = null
    }

    @Test
    fun savesOneFilePerResultWithoutOverwriting() {
        val outcome = OcrMarkdownSaver.saveResults(
            context,
            listOf("数学.pdf" to "# 数学", "英语.docx" to "# 英语"),
            at = 1_700_000_000_000L
        )
        assertEquals(2, outcome.files.size)
        assertTrue(outcome.failures.isEmpty())
        assertEquals(2, fs.files.size)
        assertTrue(fs.files.keys.all { it.startsWith("inbox/OCR_") && it.endsWith(".md") })
        assertTrue(fs.files.values.any { String(it) == "# 数学" })
        assertTrue(fs.files.values.any { String(it) == "# 英语" })
    }

    @Test
    fun sameBaseNameGetsSuffixInsteadOfOverwrite() {
        val names = listOf("数学.pdf" to "第一份", "数学.pdf" to "第二份")
        val outcome = OcrMarkdownSaver.saveResults(context, names, at = 1_700_000_000_000L)
        assertEquals(2, outcome.files.size)
        assertEquals(2, fs.files.size)
        assertTrue(outcome.files[0].fileName.endsWith(".md"))
        assertTrue(outcome.files[1].fileName.contains("_2.md"))
        assertTrue(fs.files.values.any { String(it) == "第一份" })
        assertTrue(fs.files.values.any { String(it) == "第二份" })
    }

    @Test
    fun existingInboxFileIsNotOverwritten() {
        val existing = "inbox/" + OcrMarkdownSaver.fileNameFor("数学.pdf", at = 1_700_000_000_000L)
        fs.write(existing, "旧内容".toByteArray())
        val outcome = OcrMarkdownSaver.saveResults(
            context, listOf("数学.pdf" to "新内容"), at = 1_700_000_000_000L
        )
        assertEquals(1, outcome.files.size)
        assertTrue(outcome.files[0].fileName.contains("_2.md"))
        assertEquals("旧内容", String(fs.files.getValue(existing)))
    }

    @Test
    fun illegalCharactersAreSanitized() {
        val name = OcrMarkdownSaver.fileNameFor("a/b:c*?.pdf", at = 1_700_000_000_000L)
        assertFalse(name.contains("/"))
        assertFalse(name.contains(":"))
        assertFalse(name.contains("*"))
        assertFalse(name.contains("?"))
        assertTrue(name.startsWith("OCR_"))
    }

    @Test
    fun emptyMarkdownIsRejectedPerFile() {
        val outcome = OcrMarkdownSaver.saveResults(
            context, listOf("空.pdf" to "   ", "有.pdf" to "内容"), at = 1_700_000_000_000L
        )
        assertEquals(1, outcome.files.size)
        assertEquals(1, outcome.failures.size)
        assertEquals("空.pdf", outcome.failures[0].first)
    }

    @Test
    fun mergedSaveWritesSingleFileWithSourceHeaders() {
        val outcome = OcrMarkdownSaver.saveMerged(
            context, listOf("a.pdf" to "甲", "b.pdf" to "乙"), at = 1_700_000_000_000L
        )
        assertEquals(1, outcome.files.size)
        val body = String(fs.files.values.single())
        assertTrue(body.contains("甲") && body.contains("乙"))
        assertTrue(body.contains("来源：a.pdf"))
    }

    @Test
    fun missingWorkspaceIsReportedNotSilentlyDropped() {
        VaultWorkspace.testFs = null
        val outcome = OcrMarkdownSaver.saveResults(context, listOf("a.pdf" to "内容"))
        assertEquals(0, outcome.files.size)
        assertTrue(outcome.failures.single().second.contains("尚未设置工作区"))
    }
}
