package com.yiqiu.shirohaquiz.ui.text

/**
 * 网页公式还没测出真实高度时用的占位高度估算。
 *
 * 为什么需要：WebView 的初始高度是 0（或 1dp），KaTeX 渲染完成回传真实高度之前，
 * 这一块会像被撑开的气球一样把整页往下推，表现为「切题时页面抖一下」。
 * 先按字符数与字号估一个接近真实值的行高，渲染完成后高度只做小幅修正，用户几乎看不见跳动。
 *
 * 估算刻意偏保守（宁可高一点，也不要矮）：
 * - 中日韩字符按 1.0 em 计宽，拉丁字母与数字按 0.55 em；
 * - 行内公式按 1.8 倍宽度计（分式/上下标会撑宽）；
 * - 行高至少按传入值，且给 2dp 的余量吃掉亚像素误差。
 */
internal object MathPlaceholderHeight {

    private const val LATIN_WIDTH_EM = 0.55f
    private const val CJK_WIDTH_EM = 1.0f
    private const val MATH_WIDTH_FACTOR = 1.8f
    private const val LINE_SLACK_DP = 2

    fun estimateDp(
        text: String,
        fontSizePx: Float,
        lineHeightPx: Float,
        widthPx: Float
    ): Int {
        if (text.isBlank() || fontSizePx <= 0f || widthPx <= 0f) return 0
        val lineHeight = lineHeightPx.takeIf { it > 0f } ?: fontSizePx * 1.5f
        var lines = 0
        var consumed = 0f
        var currentWidth = 0f

        fun flush() {
            lines += if (currentWidth <= 0f) 1 else kotlin.math.ceil(currentWidth / widthPx).toInt()
            currentWidth = 0f
        }

        var index = 0
        while (index < text.length) {
            val ch = text[index]
            when {
                ch == '\n' -> flush()
                ch == '$' -> {
                    // 跳过一段公式：到下一个 $ 为止，整体按放大宽度计
                    val end = text.indexOf('$', index + 1).takeIf { it > index } ?: (index + 1)
                    val body = text.substring(index + 1, end)
                    currentWidth += body.length * fontSizePx * MATH_WIDTH_EM * MATH_WIDTH_FACTOR
                    index = end
                }
                else -> currentWidth += charEm(ch) * fontSizePx
            }
            index++
            consumed++
        }
        flush()
        val total = kotlin.math.ceil(lines * lineHeight).toInt() + LINE_SLACK_DP
        // 极端长文本也不让占位撑爆一屏以上（真高度由 WebView 回来后接管）
        val cap = kotlin.math.ceil(30 * lineHeight).toInt()
        return total.coerceIn(1, cap.coerceAtLeast(1))
    }

    private const val MATH_WIDTH_EM = 0.6f

    private fun charEm(ch: Char): Float = when {
        ch.code >= 0x2E80 -> CJK_WIDTH_EM
        ch == ' ' -> 0.3f
        ch.isUpperCase() -> 0.62f
        else -> LATIN_WIDTH_EM
    }
}