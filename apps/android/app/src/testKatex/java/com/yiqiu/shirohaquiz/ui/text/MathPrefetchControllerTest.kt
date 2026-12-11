package com.yiqiu.shirohaquiz.ui.text

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 预取调度器回归：
 * 1. 滑出窗口立即取消 → 渲染回调不会再执行；
 * 2. 预取深度受限，不会因为快速滑动堆出一串离屏 WebView；
 * 3. 同一个布局键不会重复入队，避免两个任务抢同一段文本。
 *
 * 这些性质不依赖真实 WebView，所以用协程测试调度器直接验证。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MathPrefetchControllerTest {

    private fun layout(text: String) = requireNotNull(
        MathLayoutFactory.build(
            text = text,
            fontSizePx = 16f,
            lineHeightPx = 24f,
            colorArgb = 0xFF000000.toInt(),
            fontWeight = 400,
            textAlign = "left",
            maxLines = 0,
            widthDp = 320f
        )
    ) { "应该被识别为公式文本：$text" }

    /** 渲染器：记录执行过的键，然后挂起不返回（模拟 WebView 尚未回调）。 */
    private class HangingRenderer {
        val started = mutableListOf<MathRenderLayout>()
        val completed = mutableListOf<MathRenderLayout>()
        suspend fun render(target: MathPrefetchTarget) {
            started += target.key
            awaitCancellation()
            completed += target.key
        }
    }

    @Test
    fun `cancel stops the task before it can finish`() = runTest {
        val renderer = HangingRenderer()
        val controller = MathPrefetchController(backgroundScope, maxDepth = 2, renderer = renderer::render)
        val key = layout("\$x+1\$")
        assertTrue(controller.request(MathPrefetchTarget(key, "script")))
        assertEquals(1, controller.inFlight)

        controller.cancel(key)
        advanceUntilIdle()

        assertEquals(0, controller.inFlight)
        assertTrue("取消后任务不得继续执行到完成", renderer.completed.isEmpty())
    }

    @Test
    fun `prefetch depth is bounded`() = runTest {
        val renderer = HangingRenderer()
        val controller = MathPrefetchController(backgroundScope, maxDepth = 2, renderer = renderer::render)
        assertTrue(controller.request(MathPrefetchTarget(layout("\$a\$"), "s")))
        assertTrue(controller.request(MathPrefetchTarget(layout("\$b\$"), "s")))
        assertFalse("超过深度必须丢弃", controller.request(MathPrefetchTarget(layout("\$c\$"), "s")))
        advanceUntilIdle()
        assertEquals(2, renderer.started.size)
    }

    @Test
    fun `same layout is requested once`() = runTest {
        val renderer = HangingRenderer()
        val controller = MathPrefetchController(backgroundScope, maxDepth = 2, renderer = renderer::render)
        val key = layout("\$x_1\$")
        assertTrue(controller.request(MathPrefetchTarget(key, "s")))
        assertFalse("在飞任务不重复入队", controller.request(MathPrefetchTarget(key, "s")))
        advanceUntilIdle()
        assertEquals(1, renderer.started.size)
    }

    @Test
    fun `cancel outside keeps window`() = runTest {
        val renderer = HangingRenderer()
        val controller = MathPrefetchController(backgroundScope, maxDepth = 3, renderer = renderer::render)
        val keep = layout("\$keep\$")
        val drop = layout("\$drop+1\$")
        controller.request(MathPrefetchTarget(keep, "s"))
        controller.request(MathPrefetchTarget(drop, "s"))
        advanceUntilIdle()

        controller.cancelOutside(setOf(keep))
        advanceUntilIdle()

        assertEquals(1, controller.inFlight)
        assertTrue(controller.isInFlight(keep))
        assertFalse(controller.isInFlight(drop))
    }

    @Test
    fun `plain text is never prefetched`() {
        // 纯文本没有公式：不进预取，也不会创建占位 WebView
        assertEquals(null, MathLayoutFactory.build("这是一段普通题干", 16f, 24f, 0, 400, "left", 0, 320f))
        // 有 $ 但切不出公式（如价格区间）同样跳过
        assertEquals(null, MathLayoutFactory.build("价格 \$5 到 \$6", 16f, 24f, 0, 400, "left", 0, 320f))
    }
}