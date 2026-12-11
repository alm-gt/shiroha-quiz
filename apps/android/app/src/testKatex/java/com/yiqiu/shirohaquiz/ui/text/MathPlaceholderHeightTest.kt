package com.yiqiu.shirohaquiz.ui.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 占位高度必须「宁可略高，不要塌成 0」，否则切题时会看到页面从 1dp 撑开的抖动。 */
class MathPlaceholderHeightTest {

    private fun estimate(text: String, width: Float = 320f) =
        MathPlaceholderHeight.estimateDp(text, fontSizePx = 16f, lineHeightPx = 24f, widthPx = width)

    @Test
    fun `blank text has no placeholder`() {
        assertEquals(0, estimate(""))
        assertEquals(0, estimate("   "))
    }

    @Test
    fun `longer text reserves more height`() {
        val short = estimate("短题干")
        val long = estimate("这是一段很长很长的题干，" .repeat(8))
        assertTrue("长文本占位应更高：$short vs $long", long > short)
        assertTrue(short > 0)
    }

    @Test
    fun `narrower width wraps into more lines`() {
        val text = "一二三四五六七八九十一二三四五六七八九十"
        assertTrue(estimate(text, width = 160f) > estimate(text, width = 320f))
    }

    @Test
    fun `explicit newlines add lines`() {
        val single = estimate("第一行")
        val multi = estimate("第一行\n第二行\n第三行")
        assertTrue(multi > single)
    }

    @Test
    fun `math segment is wider than plain latin`() {
        val plain = estimate("abcdefghij")
        val math = estimate("\$abcdefghij\$")
        assertTrue("公式按放大宽度计：$plain vs $math", math >= plain)
    }

    @Test
    fun `placeholder is capped for huge formulas`() {
        val huge = estimate("\$" + "x".repeat(20_000) + "\$")
        assertTrue("占位不应撑爆一屏：$huge", huge <= 30 * 24 + 2)
    }
}