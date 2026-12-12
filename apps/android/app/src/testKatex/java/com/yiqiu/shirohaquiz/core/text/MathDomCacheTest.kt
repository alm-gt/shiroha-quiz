package com.yiqiu.shirohaquiz.core.text

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.ui.text.LatexSegment
import com.yiqiu.shirohaquiz.ui.text.MathRenderLayout
import com.yiqiu.shirohaquiz.ui.text.MathRenderPayload
import com.yiqiu.shirohaquiz.ui.text.MathRenderStyle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 9：DOM 渲染结果缓存。
 *
 * 重点不是「能存能取」，而是三条会直接导致数据错位的规则：
 * 1. 键必须是文本内容的哈希（文本一变就失效，不会拿旧排版冒充新题）；
 * 2. 命中路径生成的脚本必须是 `ShirohaRenderCached`，而不是重新跑 KaTeX；
 * 3. 容量上限生效（L1 不会无限涨），且 L2 能跨进程重启恢复。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MathDomCacheTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.clearRenderedHtml()
        RoomStore.awaitIdle()
        MathDomCache.clear()
    }

    @After
    fun tearDown() {
        MathDomCache.clear()
        RoomStore.install(null)
    }

    @Test
    fun hashIsStableAndContentSensitive() {
        assertEquals(MathDomCache.hashOf("a^2+b^2"), MathDomCache.hashOf("a^2+b^2"))
        assertTrue(MathDomCache.hashOf("a^2") != MathDomCache.hashOf("a^3"))
        assertEquals(64, MathDomCache.hashOf("任意中文 \$x\$").length)
    }

    @Test
    fun putThenGetRoundTripsThroughBothLayers() {
        val text = "求 \\$\\frac{1}{2}\\$ 的值"
        MathDomCache.put(context, text, "<span class=\"katex\">0.5</span>")
        assertEquals("<span class=\"katex\">0.5</span>", MathDomCache.get(text))

        // L2：清内存后 warm 仍能恢复
        MathDomCache.clear()
        assertNull(MathDomCache.get(text))
        RoomStore.awaitIdle()
        MathDomCache.warm(context)
        assertEquals("<span class=\"katex\">0.5</span>", MathDomCache.get(text))
        assertEquals(1, RoomStore.renderedHtmlCount())
    }

    @Test
    fun editedTextMissesInsteadOfServingStaleHtml() {
        MathDomCache.put(context, "原题干 \$x=1\$", "<b>old</b>")
        assertNull("文本变了必须 miss", MathDomCache.get("改过的题干 \$x=2\$"))
        assertEquals("<b>old</b>", MathDomCache.get("原题干 \$x=1\$"))
    }

    @Test
    fun blankHtmlIsNeverCached() {
        MathDomCache.put(context, "空结果 \$y\$", "")
        assertNull(MathDomCache.get("空结果 \$y\$"))
    }

    @Test
    fun memoryStaysWithinCapacity() {
        repeat(MathDomCache.MAX_ENTRIES + 40) { index ->
            MathDomCache.put(context, "text-$index \$x\$", "<i>$index</i>")
        }
        assertEquals(MathDomCache.MAX_ENTRIES, MathDomCache.size())
        // 最新的必须还在，最老的应该已被 LRU 淘汰
        assertNotNull(MathDomCache.get("text-${MathDomCache.MAX_ENTRIES + 39} \$x\$"))
        assertNull(MathDomCache.get("text-0 \$x\$"))
    }

    @Test
    fun cachedScriptBypassesKatexRenderer() {
        val layout = MathRenderLayout(
            segments = listOf(LatexSegment.Math(latex = "x^2", raw = "\$x^2\$", display = false)),
            style = MathRenderStyle(
                fontSizePx = 16f,
                lineHeightPx = 24f,
                colorArgb = 0xFF111827.toInt(),
                fontWeight = 400,
                textAlign = "left"
            ),
            widthDp = 320f
        )
        val script = MathRenderPayload.buildCachedScript(layout, generation = 7, html = "<span class=\"katex\">x²</span>")
        assertNotNull(script)
        requireNotNull(script)
        assertTrue("必须走 ShirohaRenderCached", script.startsWith("window.ShirohaRenderCached("))
        assertTrue("必须带上代次", script.contains("\"gen\":7"))
        assertTrue("必须带上宽度", script.contains("\"widthDp\":320.0") || script.contains("\"widthDp\":320"))
        assertTrue("HTML 必须作为字符串字面量嵌入", script.contains("\\u003cspan"))
        // 正常渲染脚本仍是 ShirohaRender，二者不能混淆
        val normal = MathRenderPayload.buildScript(layout, generation = 7)
        assertTrue(normal.startsWith("window.ShirohaRender("))
    }

    @Test
    fun invalidateAllClearsBothLayers() {
        MathDomCache.put(context, "\$z\$ 的题", "<b>z</b>")
        RoomStore.awaitIdle()
        assertEquals(1, RoomStore.renderedHtmlCount())

        MathDomCache.invalidateAll(context)
        RoomStore.awaitIdle()
        assertNull(MathDomCache.get("\$z\$ 的题"))
        assertEquals(0, RoomStore.renderedHtmlCount())
    }
}
