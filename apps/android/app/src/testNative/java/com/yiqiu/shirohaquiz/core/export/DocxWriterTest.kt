package com.yiqiu.shirohaquiz.core.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Round 13：本地 docx 生成器。
 *
 * 这里不追求排版还原，只锁定三件事：XML 必须合法可注入（转义正确）、
 * 表格不被拆成散段落、图片真的进了 word/media。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocxWriterTest {

    private fun entries(bytes: ByteArray): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                map[entry.name] = zip.readBytes()
            }
        }
        return map
    }

    @Test
    fun escapesXmlSpecialCharacters() {
        val bytes = DocxWriter.build("a < b & c > d \"e\"", DocxWriter.ImageResolver { null })
        val document = String(entries(bytes).getValue("word/document.xml"))
        assertTrue(document.contains("a &lt; b &amp; c &gt; d &quot;e&quot;"))
        assertFalse(document.contains("a < b & c"))
    }

    @Test
    fun headingsBecomeHeadingStyles() {
        val bytes = DocxWriter.build("# 一级\n\n## 二级", DocxWriter.ImageResolver { null })
        val document = String(entries(bytes).getValue("word/document.xml"))
        assertTrue(document.contains("""<w:pStyle w:val="Heading1"/>"""))
        assertTrue(document.contains("""<w:pStyle w:val="Heading2"/>"""))
    }

    @Test
    fun pipeTableBecomesRealTable() {
        val markdown = """
            | 题号 | 答案 |
            | --- | --- |
            | 1 | A |
        """.trimIndent()
        val bytes = DocxWriter.build(markdown, DocxWriter.ImageResolver { null })
        val document = String(entries(bytes).getValue("word/document.xml"))
        assertTrue(document.contains("<w:tbl>"))
        assertTrue(document.contains("<w:tr>"))
        assertTrue(document.contains("答案"))
        assertFalse(document.contains("| --- |"))
    }

    @Test
    fun missingImageDegradesToTextInsteadOfBrokenLink() {
        val bytes = DocxWriter.build("![](batch_images/img_0001.png)", DocxWriter.ImageResolver { null })
        val document = String(entries(bytes).getValue("word/document.xml"))
        assertTrue(document.contains("【图片缺失：batch_images/img_0001.png】"))
    }

    @Test
    fun imageIsEmbeddedIntoMedia() {
        // 1x1 透明 PNG
        val png = Base64Png.decode()
        val dir = File.createTempFile("docx_img", "").let { file ->
            file.delete(); file.mkdirs(); file
        }
        val image = File(dir, "img_0001.png").apply { writeBytes(png) }
        try {
            val bytes = DocxWriter.build(
                "[[SHIROHA_IMAGE:img_0001]]",
                DocxWriter.ImageResolver { reference -> if (reference.contains("img_0001")) image else null }
            )
            val parts = entries(bytes)
            assertTrue(parts.containsKey("word/media/image1.png"))
            val document = String(parts.getValue("word/document.xml"))
            assertTrue(document.contains("r:embed=\"rIdImg1\""))
            val rels = String(parts.getValue("word/_rels/document.xml.rels"))
            assertTrue(rels.contains("media/image1.png"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun inlineBoldAndCodeBecomeRuns() {
        val bytes = DocxWriter.build("普通**加粗**与`代码`", DocxWriter.ImageResolver { null })
        val document = String(entries(bytes).getValue("word/document.xml"))
        assertTrue(document.contains("<w:b/>"))
        assertTrue(document.contains("Consolas"))
        assertTrue(document.contains("加粗"))
        assertEquals(1, Regex("<w:p>").findAll(document).count())
    }

    private object Base64Png {
        // iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFAAH/q842iQAAAABJRU5ErkJggg
        private const val DATA =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFAAH/q842iQAAAABJRU5ErkJggg=="
        fun decode(): ByteArray = java.util.Base64.getDecoder().decode(DATA)
    }
}
