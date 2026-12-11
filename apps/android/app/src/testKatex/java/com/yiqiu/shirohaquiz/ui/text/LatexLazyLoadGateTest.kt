package com.yiqiu.shirohaquiz.ui.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 4 KaTeX 懒加载闸门回归：
 * 纯文本必须被第一道闸拦下（不切分、不建 WebView），只有带定界符的文本才可能进入渲染管线。
 */
class LatexLazyLoadGateTest {

    @Test
    fun plainTextIsBlockedBeforeSplitting() {
        val plain = listOf(
            "下列哪项属于质数？A. 4 B. 5 C. 6 D. 8",
            "（1）计算 3+5 的值",
            "通货膨胀的含义",
            "价格区间 5-6 元"
        )
        plain.forEach { text ->
            assertFalse("不含定界符不应判定为公式：$text", LatexSegmenter.looksLikeMathSource(text))
            assertFalse("containsMath 应为 false：$text", LatexSegmenter.containsMath(text))
            val segments = LatexSegmenter.split(text)
            assertEquals("不应产生多个片段：$text", 1, segments.size)
            assertTrue("应保持为纯文本：$text", segments.single() is LatexSegment.PlainText)
        }
    }

    @Test
    fun delimitersOpenTheGate() {
        val delimited = listOf("求 \$x^2+1\$ 的最小值", "设 \\(a>b\\)，则", "\\[\\int_0^1 x dx\\]")
        delimited.forEach { text ->
            assertTrue("定界符应被识别：$text", LatexSegmenter.looksLikeMathSource(text))
            assertTrue("应切出公式片段：$text", LatexSegmenter.split(text).any { it is LatexSegment.Math })
        }
    }

    @Test
    fun loneDollarWithoutFormulaStillFallsBackToPlainText() {
        // 有 $ 但没有成对公式：第二道闸必须让它退回原生 Text
        val text = "题干里只有一个孤立的 \$ 符号"
        assertTrue(LatexSegmenter.looksLikeMathSource(text))
        assertFalse(LatexSegmenter.containsMath(text))
    }
}