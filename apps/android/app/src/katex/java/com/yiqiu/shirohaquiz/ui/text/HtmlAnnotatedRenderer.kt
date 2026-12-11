package com.yiqiu.shirohaquiz.ui.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import com.yiqiu.shirohaquiz.core.text.HtmlRenderPolicy
import java.util.Locale

/**
 * 把题库里的轻量 HTML 转成 [AnnotatedString]。
 *
 * 为什么不交给 WebView：`shiroha-math.html` 的文本段一律用 `textContent` 注入，
 * 这是刻意保留的 XSS 边界——题库内容不允许变成 DOM。为了渲染 `<b>` 打开 innerHTML，
 * 等于把整条安全边界撕开。因此富文本走原生样式，公式仍然进 WebView。
 *
 * 支持：b/strong、i/em、u、s/del/strike、sup、sub、br、p/div、li、tr/td、code、font/span 颜色。
 * 表格按行拆成多行文本，图片位置给占位符；其余标签在「智能」模式剥离、「轻量」模式按原文保留。
 */
internal object HtmlAnnotatedRenderer {

    private val TAG = Regex("""<\s*(/?)\s*([a-zA-Z][a-zA-Z0-9]*)([^>]*)>""")
    private val COLOR_ATTR = Regex("""color\s*=\s*["']?\s*#?([0-9a-fA-F]{3,8})""")

    private val BASIC_TAGS = setOf("b", "strong", "i", "em", "u", "s", "del", "strike", "sup", "sub", "br")

    fun render(text: String, policy: HtmlRenderPolicy): AnnotatedString {
        if (text.isEmpty()) return AnnotatedString("")
        if (policy == HtmlRenderPolicy.OFF) return AnnotatedString(text)

        val light = policy == HtmlRenderPolicy.LIGHT
        val result = buildAnnotatedString {
            val stack = ArrayDeque<SpanStyle>()
            var lastWasNewline = true

            fun current(): SpanStyle = stack.lastOrNull() ?: SpanStyle()
            fun push(style: SpanStyle) {
                stack.addLast(current().merge(style))
            }
            fun pop() {
                if (stack.isNotEmpty()) stack.removeLast()
            }
            fun appendPlain(value: String, style: SpanStyle = current()) {
                if (value.isEmpty()) return
                if (style == SpanStyle()) {
                    append(value)
                } else {
                    pushStyle(style)
                    append(value)
                    pop()
                }
                lastWasNewline = value.endsWith('\n')
            }
            fun newline() {
                if (!lastWasNewline) {
                    append('\n')
                    lastWasNewline = true
                }
            }

            var index = 0
            TAG.findAll(text).forEach { match ->
                if (match.range.first > index) {
                    val chunk = decodeEntities(text.substring(index, match.range.first))
                    if (chunk.isNotEmpty()) {
                        appendPlain(chunk)
                    }
                }
                val closing = match.groupValues[1] == "/"
                val name = match.groupValues[2].lowercase(Locale.ROOT)
                val attrs = match.groupValues[3]

                when {
                    name in BASIC_TAGS -> {
                        if (name == "br") {
                            if (!closing) newline()
                        } else if (!closing) {
                            push(styleFor(name))
                        } else {
                            pop()
                        }
                    }

                    light -> appendPlain(text.substring(match.range.first, match.range.last + 1))

                    else -> when (name) {
                        "p", "div" -> if (closing) newline()
                        "li" -> {
                            newline()
                            if (!closing) appendPlain("· ")
                        }
                        "tr" -> if (closing) newline()
                        "td", "th" -> if (closing) appendPlain("  ")
                        "code" -> {
                            if (!closing) push(SpanStyle(fontFamily = FontFamily.Monospace)) else pop()
                        }
                        "font", "span" -> {
                            val parsed = COLOR_ATTR.find(attrs)?.groupValues?.get(1)?.let(::parseColor)
                            if (!closing && parsed != null) {
                                push(SpanStyle(color = parsed))
                            } else if (closing) {
                                pop()
                            }
                        }
                        "img" -> appendPlain("[图]")
                        else -> Unit
                    }
                }
                index = match.range.last + 1
            }
            if (index < text.length) {
                val tail = decodeEntities(text.substring(index))
                if (tail.isNotEmpty()) appendPlain(tail)
            }
        }
        return result.trimTrailing()
    }

    private fun AnnotatedString.trimTrailing(): AnnotatedString {
        var end = text.length
        while (end > 0 && (text[end - 1] == '\n' || text[end - 1] == ' ')) end--
        if (end == text.length) return this
        return subSequence(0, end)
    }

    private fun styleFor(name: String): SpanStyle = when (name) {
        "b", "strong" -> SpanStyle(fontWeight = FontWeight.Bold)
        "i", "em" -> SpanStyle(fontStyle = FontStyle.Italic)
        "u" -> SpanStyle(textDecoration = TextDecoration.Underline)
        "s", "del", "strike" -> SpanStyle(textDecoration = TextDecoration.LineThrough)
        "sup" -> SpanStyle(baselineShift = BaselineShift.Superscript)
        "sub" -> SpanStyle(baselineShift = BaselineShift.Subscript)
        else -> SpanStyle()
    }

    private fun decodeEntities(raw: String): String {
        if (raw.indexOf('&') < 0) return raw
        return raw
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
    }

    private fun parseColor(value: String): Color? {
        val hex = value.trim().removePrefix("#")
        return runCatching {
            when (hex.length) {
                3 -> Color(
                    red = nibble(hex[0]) * 17,
                    green = nibble(hex[1]) * 17,
                    blue = nibble(hex[2]) * 17
                )
                6 -> Color(0xFF000000.toInt() or hex.toLong(16).toInt())
                8 -> Color(hex.toLong(16).toInt())
                else -> null
            }
        }.getOrNull()
    }

    private fun nibble(ch: Char): Int {
        val digit = Character.digit(ch, 16)
        return if (digit < 0) 0 else digit
    }
}