package com.yiqiu.shirohaquiz.document

import android.content.Context
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.core.vault.WorkspaceFs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Round 12/13：识别结果落盘。
 *
 * 关注点不是「写进去了」，而是「多个文件互相不覆盖」「没工作区时明确拒绝」
 * 「图片有独立目录且 md 用相对路径引用」「导出开关真的能关掉某一种产物」——
 * 这几件事坏掉任何一个，用户都会直接丢数据。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrMarkdownSaverTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private class MemoryFs : WorkspaceFs {
        val files = linkedMapOf<String, ByteArray>()

        // 与真实 SAF 实现对齐：目录本身也会出现在 listFiles 结果里（子目录名，size=0）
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

        override fun exists(path: String): Boolean =
            files.keys.any { it == path || it.startsWith("$path/") }

        override fun read(path: String): ByteArray? = files[path]

        override fun write(path: String, bytes: ByteArray): Boolean {
            files[path] = bytes
            return true
        }
    }

    private lateinit var fs: MemoryFs
    private lateinit var imageDir: File

    @Before
    fun setUp() {
        fs = MemoryFs()
        VaultWorkspace.testFs = fs
        imageDir = File.createTempFile("ocr_images", "").let { file ->
            file.delete()
            file.mkdirs()
            file
        }
    }

    @After
    fun tearDown() {
        VaultWorkspace.testFs = null
        imageDir.deleteRecursively()
    }

    private fun bundle(
        name: String,
        markdown: String,
        images: List<String> = emptyList(),
        docx: ByteArray? = null
    ): OcrMarkdownSaver.Bundle {
        val files = images.map { imageName ->
            File(imageDir, imageName).apply { writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)) }
        }
        return OcrMarkdownSaver.Bundle(name, markdown, files, docx)
    }

    @Test
    fun savesOneMarkdownPerResultWithoutOverwriting() {
        val outcome = OcrMarkdownSaver.saveResults(
            context,
            listOf(bundle("数学.pdf", "# 数学"), bundle("英语.docx", "# 英语")),
            formats = setOf(OcrExportFormat.MARKDOWN),
            at = 1_700_000_000_000L
        )
        assertEquals(2, outcome.files.size)
        assertTrue(outcome.failures.isEmpty())
        assertEquals(2, fs.files.size)
        assertTrue(fs.files.keys.all { it.startsWith("ocr/OCR_") && it.endsWith(".md") })
        assertTrue(fs.files.values.any { String(it) == "# 数学" })
        assertTrue(fs.files.values.any { String(it) == "# 英语" })
        assertEquals(2, outcome.markdownCount)
        assertEquals(0, outcome.docxCount)
    }

    @Test
    fun sameBaseNameGetsSuffixInsteadOfOverwrite() {
        val names = listOf(bundle("数学.pdf", "第一份"), bundle("数学.pdf", "第二份"))
        val outcome = OcrMarkdownSaver.saveResults(
            context, names, formats = setOf(OcrExportFormat.MARKDOWN), at = 1_700_000_000_000L
        )
        assertEquals(2, outcome.files.size)
        assertEquals(2, fs.files.size)
        assertTrue(outcome.files[0].fileName.endsWith(".md"))
        assertTrue(outcome.files[1].path.contains("_2/"))
        assertTrue(fs.files.values.any { String(it) == "第一份" })
        assertTrue(fs.files.values.any { String(it) == "第二份" })
    }

    @Test
    fun existingExportFolderIsNotOverwritten() {
        val name = OcrMarkdownSaver.fileNameFor("数学.pdf", at = 1_700_000_000_000L).removeSuffix(".md")
        val existing = "ocr/$name/$name.md"
        fs.write(existing, "旧内容".toByteArray())
        val outcome = OcrMarkdownSaver.saveResults(
            context, listOf(bundle("数学.pdf", "新内容")),
            formats = setOf(OcrExportFormat.MARKDOWN), at = 1_700_000_000_000L
        )
        assertEquals(1, outcome.files.size)
        assertTrue(outcome.files[0].path.contains("_2/"))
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
            context,
            listOf(bundle("空.pdf", "   "), bundle("有.pdf", "内容")),
            formats = setOf(OcrExportFormat.MARKDOWN),
            at = 1_700_000_000_000L
        )
        assertEquals(1, outcome.files.size)
        assertEquals(1, outcome.failures.size)
        assertEquals("空.pdf", outcome.failures[0].first)
    }

    @Test
    fun mergedSaveWritesSingleFileWithSourceHeaders() {
        val outcome = OcrMarkdownSaver.saveMerged(
            context, listOf(bundle("a.pdf", "甲"), bundle("b.pdf", "乙")),
            formats = setOf(OcrExportFormat.MARKDOWN), at = 1_700_000_000_000L
        )
        assertEquals(1, outcome.files.size)
        val body = String(fs.files.values.single())
        assertTrue(body.contains("甲") && body.contains("乙"))
        assertTrue(body.contains("来源：a.pdf"))
    }

    @Test
    fun missingWorkspaceIsReportedNotSilentlyDropped() {
        VaultWorkspace.testFs = null
        val outcome = OcrMarkdownSaver.saveResults(context, listOf(bundle("a.pdf", "内容")))
        assertEquals(0, outcome.files.size)
        assertTrue(outcome.failures.single().second.contains("尚未设置工作区"))
    }

    // ------------------------------------------------------------ Round 13：多格式

    @Test
    fun imagesGoIntoPerDocumentFolderAndMarkdownUsesRelativePath() {
        val outcome = OcrMarkdownSaver.saveResults(
            context,
            listOf(
                bundle(
                    "作业.pdf",
                    "第一题\n\n[[SHIROHA_IMAGE:img_0001]]\n\n第二题",
                    images = listOf("img_0001.png")
                )
            ),
            formats = OcrExportFormat.entries.toSet(),
            at = 1_700_000_000_000L
        )
        val mdEntry = fs.files.entries.first { it.key.endsWith(".md") }
        val folderPath = mdEntry.key.substringBeforeLast('/')
        val mdName = mdEntry.key.substringAfterLast('/').removeSuffix(".md")

        assertTrue(mdEntry.key.startsWith("ocr/$mdName/"))
        assertTrue(fs.files.containsKey("$folderPath/image/img_0001.png"))
        val body = String(mdEntry.value)
        assertTrue(body.contains("![图片](image/img_0001.png)"))
        assertFalse(body.contains("SHIROHA_IMAGE"))
        assertTrue(fs.files.containsKey("$folderPath/$mdName.docx"))
        assertEquals(1, outcome.markdownCount)
        assertEquals(1, outcome.docxCount)
        assertEquals(1, outcome.imageCount)
    }

    @Test
    fun disablingImagesLeavesTextPlaceholderInsteadOfDeadLink() {
        val outcome = OcrMarkdownSaver.saveResults(
            context,
            listOf(bundle("作业.pdf", "[[SHIROHA_IMAGE:img_0001]]", images = listOf("img_0001.png"))),
            formats = setOf(OcrExportFormat.MARKDOWN),
            at = 1_700_000_000_000L
        )
        val body = String(fs.files.values.single())
        assertTrue(body.contains("【图片未导出：img_0001】"))
        assertFalse(fs.files.keys.any { it.contains("/image/") })
        assertEquals(1, outcome.notes.size)
    }

    @Test
    fun disablingMarkdownStillWritesDocxAndImages() {
        OcrMarkdownSaver.saveResults(
            context,
            listOf(bundle("作业.pdf", "题一", images = listOf("img_0001.png"))),
            formats = setOf(OcrExportFormat.DOCX, OcrExportFormat.IMAGES),
            at = 1_700_000_000_000L
        )
        assertFalse(fs.files.keys.any { it.endsWith(".md") })
        assertTrue(fs.files.keys.any { it.endsWith(".docx") })
        assertTrue(fs.files.keys.any { it.endsWith("/image/img_0001.png") })
    }

    @Test
    fun mineruDocxIsReusedVerbatim() {
        val original = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 1, 2, 3)
        OcrMarkdownSaver.saveResults(
            context,
            listOf(bundle("作业.pdf", "题一", docx = original)),
            formats = setOf(OcrExportFormat.DOCX),
            at = 1_700_000_000_000L
        )
        val written = fs.files.entries.first { it.key.endsWith(".docx") }.value
        assertTrue(original.contentEquals(written))
    }

    @Test
    fun generatedDocxIsAValidZipWithDocumentPart() {
        OcrMarkdownSaver.saveResults(
            context,
            listOf(bundle("作业.pdf", "# 标题\n\n正文")),
            formats = setOf(OcrExportFormat.DOCX),
            at = 1_700_000_000_000L
        )
        val docx = fs.files.entries.first { it.key.endsWith(".docx") }.value
        val entries = mutableListOf<String>()
        ZipInputStream(docx.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries += entry.name
            }
        }
        assertTrue(entries.contains("word/document.xml"))
        assertTrue(entries.contains("[Content_Types].xml"))
        assertTrue(entries.contains("word/styles.xml"))
    }

    @Test
    fun mergedExportKeepsImageNamesUniquePerSource() {
        OcrMarkdownSaver.saveMerged(
            context,
            listOf(
                bundle("甲.pdf", "[[SHIROHA_IMAGE:img_0001]]", images = listOf("img_0001.png")),
                bundle("乙.pdf", "[[SHIROHA_IMAGE:img_0001]]", images = listOf("img_0001.png"))
            ),
            formats = OcrExportFormat.entries.toSet(),
            at = 1_700_000_000_000L
        )
        val images = fs.files.keys.filter { it.contains("/image/") }
        assertEquals(2, images.size)
        assertEquals(2, images.distinct().size)
        val body = String(fs.files.entries.first { it.key.endsWith(".md") }.value)
        assertFalse(body.contains("SHIROHA_IMAGE"))
        images.forEach { assertTrue(body.contains(it.substringAfterLast('/'))) }
        // 目录名带秒级时间戳，不能用 contains("_2") 判断，直接看目录名是否有 _2 后缀
        assertNull(fs.files.keys.firstOrNull { key ->
            key.startsWith("ocr/") && key.removePrefix("ocr/").substringBefore('/').endsWith("_2")
        })
    }

    @Test
    fun exportFormatSelectionFallsBackToAllWhenEmpty() {
        val keys = OcrExportFormat.values().map { it.key }
        assertEquals(listOf("md", "docx", "images"), keys)
        assertTrue(selectedFormats(emptyList()).size == 3)
        assertEquals(setOf(OcrExportFormat.MARKDOWN), selectedFormats(listOf("md", "bogus")))
    }
}
