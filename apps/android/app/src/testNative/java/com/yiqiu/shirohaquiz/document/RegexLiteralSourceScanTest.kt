package com.yiqiu.shirohaquiz.document

import java.io.File
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Round 12.3：把所有源码里的 `Regex("…")` 字面量当正则编译一遍。
 *
 * 事故根因是「正则字符串写错一个反斜杠」——`[\r\n/\\]` 少写一半，`\` 把 `]` 吃掉，
 * 运行期抛 `PatternSyntaxException`，而且要到用户点「开始识别」时才炸。
 * 这种错误编译期完全发现不了，只能靠把所有静态正则在这里全编译一次。
 *
 * 只处理单行、无 `$` 模板的字面量（多行串与拼接无法静态解析，跳过）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RegexLiteralSourceScanTest {

    private val literal = Regex("""Regex\("((?:[^"\\]|\\.)*)"""")

    @Test
    fun everyRegexLiteralInSourceCompiles() {
        val roots = listOf("src/native/java", "src/main/java").map(::File).filter { it.isDirectory }
        assertTrue("找不到源码目录，工作目录：${File(".").absolutePath}", roots.isNotEmpty())

        val failures = mutableListOf<String>()
        var scanned = 0
        roots.forEach { root ->
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                file.readLines(Charsets.UTF_8).forEachIndexed { index, line ->
                    val trimmed = line.trimStart()
                    // 注释/KDoc 里的示例不是真实正则，不要误报
                    if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                        return@forEachIndexed
                    }
                    val match = literal.find(line) ?: return@forEachIndexed
                    val raw = match.groupValues[1]
                    if ('$' in raw) return@forEachIndexed
                    val regex = decodeKotlin(raw)
                    scanned++
                    try {
                        Pattern.compile(regex)
                    } catch (error: PatternSyntaxException) {
                        failures += "${file.path}:${index + 1}  Kotlin=\"$raw\"  正则=$regex\n    ${error.message}"
                    }
                }
            }
        }
        assertTrue("一个正则都没扫到，测试失效", scanned > 20)
        assertTrue("存在无法编译的正则字面量：\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    /** 把 Kotlin 字符串字面量的转义还原成正则实际收到的文本。 */
    private fun decodeKotlin(raw: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '\\' || i == raw.length - 1) {
                out.append(c)
                i++
                continue
            }
            when (val next = raw[i + 1]) {
                'n' -> { out.append('\n'); i += 2 }
                'r' -> { out.append('\r'); i += 2 }
                't' -> { out.append('\t'); i += 2 }
                'b' -> { out.append('\b'); i += 2 }
                '0' -> { out.append('\u0000'); i += 2 }
                '\\', '"', '\'', '$' -> { out.append(next); i += 2 }
                'u' -> {
                    val hex = raw.substring(i + 2, (i + 6).coerceAtMost(raw.length))
                    val code = hex.toIntOrNull(16)
                    if (code != null && hex.length == 4) {
                        out.append(code.toChar())
                        i += 6
                    } else {
                        out.append(raw.substring(i, i + 2)); i += 2
                    }
                }
                else -> { out.append('\\').append(next); i += 2 }
            }
        }
        return out.toString()
    }
}
