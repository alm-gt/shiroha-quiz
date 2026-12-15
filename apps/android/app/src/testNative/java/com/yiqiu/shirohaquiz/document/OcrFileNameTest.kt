package com.yiqiu.shirohaquiz.document

import java.util.regex.PatternSyntaxException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Round 12.3：文件名净化正则。
 *
 * 线上事故：`Regex("[\r\n/\\]")` 经 Kotlin 转义后，交给 `Pattern` 的正文是 `[␍␊/\]`——
 * 末尾那个 `\` 把 `]` 转义掉了，字符类不闭合，于是批量识别一开始就抛
 * `Missing closing bracket in character class near index 3`，且异常只写进 UI 文案。
 *
 * 这里锁三件事：
 * 1. 现在的字符类能编译，`/` 与 `\` 都命中；
 * 2. 旧的错误写法确实会抛 `Missing closing bracket`（证明测试抓得住这类 bug）；
 * 3. 净化的输出形状符合预期（CR/LF/斜杠/反斜杠都换成 `_`）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrFileNameTest {

    @Test
    fun illegalCharsClassCompilesAndMatchesSlashAndBackslash() {
        // 能编译（不抛任何异常）本身就是第一道断言
        val regex = OcrFileName.ILLEGAL_CHARS
        assertTrue("正斜杠必须命中", regex.containsMatchIn("a/b"))
        assertTrue("反斜杠必须命中", regex.containsMatchIn("C:\\Users\\file.docx"))
        assertTrue("CR 必须命中", regex.containsMatchIn("a\rb"))
        assertTrue("LF 必须命中", regex.containsMatchIn("a\nb"))
        assertFalse("普通字母不应命中", regex.containsMatchIn("document.docx"))
    }

    @Test
    fun legacyBrokenLiteralIsRejectedByPattern() {
        // 与事故现场完全一致：Kotlin 转义后正则正文为 [␍␊/\]，反斜杠吃掉了右括号
        val broken = "[\r\n/\\]"
        val error = runCatching { Regex(broken) }.exceptionOrNull()
        assertTrue("旧写法必须编译失败，实际：$error", error is PatternSyntaxException)
        // 提示文案随运行时而异：Android 上是 "Missing closing bracket in character class"，
        // JVM（Robolectric）上是 "Unclosed character class"——两者都说明字符类没闭合。
        val message = error?.message.orEmpty()
        assertTrue(
            "错误信息必须指向未闭合的字符类，实际：$message",
            message.contains("closing bracket") || message.contains("Unclosed character class")
        )
        // 正确写法（正则正文 [\r\n/\\]，Kotlin 字面量四个反斜杠）
        assertTrue(runCatching { Regex("[\\r\\n/\\\\]") }.isSuccess)
    }

    @Test
    fun sanitizeAnyReplacesSeparatorsAndControlChars() {
        assertEquals("a_b_c__d.docx", OcrFileName.sanitizeAny("a/b\\c\r\nd.docx"))
        assertEquals("C:_Users_x.docx", OcrFileName.sanitizeAny("C:\\Users\\x.docx"))
        assertEquals("首尾空白会被 trim", "plain.docx", OcrFileName.sanitizeAny("  plain.docx  "))
        assertEquals("空名退回 document", "document", OcrFileName.sanitizeAny("   "))
    }

    @Test
    fun sanitizePdfKeepsSinglePdfSuffix() {
        assertEquals("doc.pdf", OcrFileName.sanitizePdf("doc"))
        assertEquals("doc.pdf", OcrFileName.sanitizePdf("doc.pdf"))
        assertEquals("dir_doc.pdf", OcrFileName.sanitizePdf("dir/doc"))
        assertEquals("PDF 大写后缀不重复加", "x.PDF", OcrFileName.sanitizePdf("x.PDF"))
    }

    @Test
    fun sanitizeAnyRespectsLengthLimit() {
        val long = "字".repeat(200) + "/tail"
        assertEquals(120, OcrFileName.sanitizeAny(long).length)
    }
}
