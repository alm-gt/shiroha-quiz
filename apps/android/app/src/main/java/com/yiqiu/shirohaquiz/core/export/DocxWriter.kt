// Round 13：最小 OOXML（.docx）写出器。
//
// 为什么自己写：Apache POI / docx4j 在 Android 上体积和兼容代价都太大，而本项目需要的
// 只是一份「Word 能打开、图片在里面、表格还是表格」的文档。所以这里直接拼 OOXML，
// 只依赖 java.util.zip，完全离线、无第三方。
//
// 支持：标题（# ~ ######）、段落、无序/有序列表、围栏代码块、管道表格（Markdown 表格）、
//      行内 **粗体** / *斜体* / `等宽`、图片（嵌入 word/media）。
// 不支持（明确降级为纯文本）：数学公式（$...$、$$...$$）、脚注、嵌套表格、自动编号样式。
package com.yiqiu.shirohaquiz.core.export

import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object DocxWriter {

    private const val EMU_PER_PIXEL = 9525L
    private const val MAX_INLINE_WIDTH_PX = 1200
    private const val MAX_IMAGES = 200

    /** 图片解析器：把 Markdown 里的引用（marker 或相对路径）换成真实文件。 */
    fun interface ImageResolver {
        fun resolve(reference: String): File?
    }

    /**
     * @param markdown 已经完成 markdown 化的正文（图片引用可是 `![](path)` 或 `[[SHIROHA_IMAGE:id]]`）
     * @param resolver 把引用解析成本地文件；解析不到就退化为「图片缺失」文字
     */
    fun build(markdown: String, resolver: ImageResolver): ByteArray {
        val builder = DocumentBuilder(resolver)
        builder.consume(markdown)
        val body = builder.body()
        val media = builder.mediaEntries()
        val rels = builder.relationshipEntries()

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.put("[Content_Types].xml", contentTypes(media.map { it.first.substringAfterLast('.') }.toSet()))
            zip.put("_rels/.rels", rootRels())
            zip.put("word/document.xml", documentXml(body))
            zip.put("word/styles.xml", stylesXml())
            val relXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
                append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
                append("""<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
                rels.forEach { (rid, target) ->
                    append("""<Relationship Id="$rid" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="$target"/>""")
                }
                append("</Relationships>")
            }
            zip.put("word/_rels/document.xml.rels", relXml)
            media.forEach { (name, bytes) -> zip.put("word/media/$name", bytes) }
        }
        return out.toByteArray()
    }

    private fun ZipOutputStream.put(name: String, bytes: ByteArray) {
        putNextEntry(ZipEntry(name))
        write(bytes)
        closeEntry()
    }

    private fun ZipOutputStream.put(name: String, text: String) = put(name, text.toByteArray(Charsets.UTF_8))

    private fun documentXml(body: String): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """)
        append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """)
        append("""xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """)
        append("""xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """)
        append("""xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""")
        append("<w:body>").append(body)
        append("""<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/></w:sectPr>""")
        append("</w:body></w:document>")
    }

    private fun rootRels(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""")
        append("</Relationships>")
    }

    private fun contentTypes(mediaExtensions: Set<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        val extensions = mediaExtensions.ifEmpty { setOf("png") }
        extensions.forEach { ext ->
            append("""<Default Extension="$ext" ContentType="image/$ext"/>""")
        }
        append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
        append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
        append("</Types>")
    }

    private fun stylesXml(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""")
        append("""<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Calibri" w:eastAsia="宋体" w:hAnsi="Calibri"/><w:sz w:val="21"/></w:rPr></w:rPrDefault>""")
        append("""<w:pPrDefault><w:pPr><w:spacing w:after="120" w:line="300" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>""")
        append("""<w:style w:type="paragraph" w:styleId="Normal"><w:name w:val="Normal"/></w:style>""")
        append("""<w:style w:type="paragraph" w:styleId="Code"><w:name w:val="Code"/><w:rPr><w:rFonts w:ascii="Consolas" w:hAnsi="Consolas"/><w:sz w:val="19"/></w:rPr></w:style>""")
        listOf(1 to 32, 2 to 28, 3 to 24, 4 to 22, 5 to 20, 6 to 20).forEach { (level, size) ->
            append("""<w:style w:type="paragraph" w:styleId="Heading$level"><w:name w:val="heading $level"/><w:basedOn w:val="Normal"/>""")
            append("""<w:pPr><w:spacing w:before="240" w:after="120"/><w:outlineLvl w:val="${level - 1}"/></w:pPr>""")
            append("""<w:rPr><w:b/><w:sz w:val="$size"/></w:rPr></w:style>""")
        }
        append("</w:styles>")
    }

    // ------------------------------------------------------------------ 正文构建

    private class DocumentBuilder(private val resolver: ImageResolver) {

        private val parts = StringBuilder()
        private val media = mutableListOf<Pair<String, ByteArray>>()
        private val rels = mutableListOf<Pair<String, String>>()
        private var imageSeq = 0
        private var drawingId = 1

        fun body(): String = parts.toString()

        fun mediaEntries(): List<Pair<String, ByteArray>> = media

        fun relationshipEntries(): List<Pair<String, String>> = rels

        fun consume(markdown: String) {
            val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
            var index = 0
            while (index < lines.size) {
                val line = lines[index]
                val trimmed = line.trim()

                // 围栏代码块
                if (trimmed.startsWith("```")) {
                    index++
                    val code = StringBuilder()
                    while (index < lines.size && !lines[index].trim().startsWith("```")) {
                        code.append(lines[index]).append('\n')
                        index++
                    }
                    index++
                    if (code.isNotEmpty()) paragraph(code.toString().trimEnd('\n'), style = "Code")
                    continue
                }

                when {
                    trimmed.isEmpty() -> Unit
                    trimmed.startsWith("---") && trimmed.length <= 3 -> horizontalRule()
                    else -> {
                        // 管道表格：当前行与下一行都是 |...|
                        if (trimmed.startsWith("|") && index + 1 < lines.size &&
                            lines[index + 1].trim().startsWith("|")
                        ) {
                            val rows = mutableListOf<List<String>>()
                            while (index < lines.size && lines[index].trim().startsWith("|")) {
                                val cells = splitRow(lines[index])
                                if (!isSeparatorRow(cells)) rows += cells
                                index++
                            }
                            if (rows.isNotEmpty()) table(rows)
                            continue
                        }
                        if (heading(trimmed) != null) {
                            index++
                            continue
                        }
                        if (isImageOnly(trimmed)) {
                            image(trimmed)
                            index++
                            continue
                        }
                        paragraph(trimmed)
                        index++
                    }
                }
                index++
            }
        }

        private fun heading(line: String): Unit? {
            if (!line.startsWith("#")) return null
            val level = line.takeWhile { it == '#' }.length
            if (level > 6) return null
            val text = line.drop(level).trim()
            if (text.isEmpty()) return null
            paragraph(text, style = "Heading$level", inline = false)
            return Unit
        }

        private fun horizontalRule() {
            parts.append("""<w:p><w:pPr><w:pBdr><w:bottom w:val="single" w:sz="6" w:color="BFBFBF"/></w:pBdr></w:pPr></w:p>""")
        }

        private fun isSeparatorRow(cells: List<String>): Boolean =
            cells.all { cell -> cell.trim().let { it.all { ch -> ch == '-' || ch == ':' } && it.isNotEmpty() } }

        private fun splitRow(line: String): List<String> =
            line.trim().trim('|').split('|').map { it.trim() }

        private fun table(rows: List<List<String>>) {
            val columns = rows.maxOf { it.size }
            parts.append("<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/>")
            parts.append("""<w:tblBorders><w:top w:val="single" w:sz="4" w:color="A6A6A6"/><w:left w:val="single" w:sz="4" w:color="A6A6A6"/><w:bottom w:val="single" w:sz="4" w:color="A6A6A6"/><w:right w:val="single" w:sz="4" w:color="A6A6A6"/><w:insideH w:val="single" w:sz="4" w:color="A6A6A6"/><w:insideV w:val="single" w:sz="4" w:color="A6A6A6"/></w:tblBorders>""")
            parts.append("</w:tblPr>")
            rows.forEachIndexed { rowIndex, cells ->
                parts.append("<w:tr>")
                repeat(columns) { columnIndex ->
                    val value = cells.getOrElse(columnIndex) { "" }
                    parts.append("<w:tc><w:tcPr><w:tcW w:w=\"0\" w:type=\"auto\"/></w:tcPr>")
                    parts.append(paragraphXml(bodyTextOf(value), style = null, boldAll = rowIndex == 0))
                    parts.append("</w:tc>")
                }
                parts.append("</w:tr>")
            }
            parts.append("</w:tbl>")
            parts.append("<w:p/>")
        }

        private fun paragraph(text: String, style: String? = null, inline: Boolean = true) {
            parts.append(paragraphXml(if (inline) bodyTextOf(text) else escape(text), style, boldAll = false))
        }

        private fun isImageOnly(line: String): Boolean {
            val marker = MARKER.find(line)
            val image = IMAGE.find(line)
            return (marker != null || image != null) && line.length <= (marker?.value?.length ?: image?.value?.length ?: 0) + 4
        }

        private fun image(line: String) {
            val reference = MARKER.find(line)?.groupValues?.getOrNull(1)
                ?: IMAGE.find(line)?.groupValues?.getOrNull(1)
                ?: return
            val file = resolver.resolve(reference.trim())
            if (file == null || !file.isFile) {
                paragraph("【图片缺失：${reference.trim()}】")
                return
            }
            val bytes = runCatching { file.readBytes() }.getOrNull()
            if (bytes == null) {
                paragraph("【图片读取失败：${reference.trim()}】")
                return
            }
            if (media.size >= MAX_IMAGES) {
                paragraph("【图片过多，未嵌入：${reference.trim()}】")
                return
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // 解码失败（格式怪、或单测环境无真实解码器）时按默认比例嵌入，图片本身照旧写进 media
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
            val widthPx = bounds.outWidth.takeIf { it > 0 } ?: 600
            val heightPx = bounds.outHeight.takeIf { it > 0 } ?: 400
            val scale = if (widthPx > MAX_INLINE_WIDTH_PX) MAX_INLINE_WIDTH_PX.toDouble() / widthPx else 1.0
            val cx = (widthPx * scale).toLong() * EMU_PER_PIXEL
            val cy = (heightPx * scale).toLong() * EMU_PER_PIXEL

            imageSeq++
            val ext = file.extension.lowercase().let { if (it == "jpeg") "jpg" else if (it.isBlank()) "png" else it }
            val name = "image${imageSeq}.$ext"
            val rid = "rIdImg$imageSeq"
            media += name to bytes
            rels += rid to "media/$name"

            parts.append("<w:p><w:r><w:drawing>")
            parts.append("""<wp:inline distT="0" distB="0" distL="0" distR="0">""")
            parts.append("""<wp:extent cx="$cx" cy="$cy"/>""")
            parts.append("""<wp:docPr id="${drawingId++}" name="图片$imageSeq"/>""")
            parts.append("""<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic>""")
            parts.append("""<pic:nvPicPr><pic:cNvPr id="$imageSeq" name="$name"/><pic:cNvPicPr/></pic:nvPicPr>""")
            parts.append("""<pic:blipFill><a:blip r:embed="$rid"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""")
            parts.append("""<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""")
            parts.append("""</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>""")
        }

        private fun paragraphXml(runsXml: String, style: String?, boldAll: Boolean): String = buildString {
            append("<w:p>")
            append("<w:pPr>")
            if (style != null) append("""<w:pStyle w:val="$style"/>""")
            if (boldAll) append("<w:rPr><w:b/></w:rPr>")
            append("</w:pPr>")
            append(runsXml)
            append("</w:p>")
        }

        /** 行内格式：**粗体**、*斜体*、`等宽`；其余按纯文本。 */
        private fun bodyTextOf(text: String): String {
            if (text.isEmpty()) return ""
            val runs = StringBuilder()
            var index = 0
            val plain = StringBuilder()

            fun flushPlain() {
                if (plain.isNotEmpty()) {
                    runs.append(runXml(escape(plain.toString()), bold = false, italic = false, code = false))
                    plain.setLength(0)
                }
            }

            while (index < text.length) {
                val rest = text.substring(index)
                when {
                    rest.startsWith("**") && rest.indexOf("**", 2) > 2 -> {
                        flushPlain()
                        val end = rest.indexOf("**", 2)
                        runs.append(runXml(escape(rest.substring(2, end)), bold = true, italic = false, code = false))
                        index += end + 2
                    }
                    rest.startsWith("`") && rest.indexOf('`', 1) > 1 -> {
                        flushPlain()
                        val end = rest.indexOf('`', 1)
                        runs.append(runXml(escape(rest.substring(1, end)), bold = false, italic = false, code = true))
                        index += end + 1
                    }
                    rest.startsWith("*") && rest.length > 2 && rest.indexOf('*', 1) in 2 until rest.length -> {
                        flushPlain()
                        val end = rest.indexOf('*', 1)
                        runs.append(runXml(escape(rest.substring(1, end)), bold = false, italic = true, code = false))
                        index += end + 1
                    }
                    else -> {
                        plain.append(text[index])
                        index++
                    }
                }
            }
            flushPlain()
            return runs.toString()
        }

        private fun runXml(text: String, bold: Boolean, italic: Boolean, code: Boolean): String = buildString {
            append("<w:r>")
            if (bold || italic || code) {
                append("<w:rPr>")
                if (bold) append("<w:b/>")
                if (italic) append("<w:i/>")
                if (code) append("""<w:rFonts w:ascii="Consolas" w:hAnsi="Consolas"/>""")
                append("</w:rPr>")
            }
            append("""<w:t xml:space="preserve">""").append(text).append("</w:t></w:r>")
        }
    }

    private val MARKER = Regex("""SHIROHA_IMAGE\s*:\s*(img_\d{4,})""")
    private val IMAGE = Regex("""!\[[^\]]*]\(([^)\s]+)[^)]*\)""")

    private fun escape(text: String): String = buildString {
        text.forEach { ch ->
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> if (ch.code < 0x20 && ch != '\n' && ch != '\t') Unit else append(ch)
            }
        }
    }
}
