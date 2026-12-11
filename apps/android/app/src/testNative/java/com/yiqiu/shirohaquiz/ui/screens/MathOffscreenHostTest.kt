package com.yiqiu.shirohaquiz.ui.screens

import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.yiqiu.shirohaquiz.ui.text.MATH_OFFSCREEN_HOST_TAG
import com.yiqiu.shirohaquiz.ui.text.MathOffscreenRenderHost
import com.yiqiu.shirohaquiz.ui.theme.ShirohaQuizTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Round 7 渲染回归：离屏预渲染必须有一个「真实挂到窗口上」的 1dp 容器，
 * 否则 Chromium 会挂起渲染，预取等于白做。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class MathOffscreenHostTest {

    @Test
    fun offscreenHostIsMounted() {
        val (tags, attached) = render { MathOffscreenRenderHost() }
        assertTrue("离屏宿主应存在，实际语义标签：$tags", tags.contains(MATH_OFFSCREEN_HOST_TAG))
        assertTrue("离屏宿主必须真实 attach 到窗口，否则渲染会被挂起", attached)
    }

    private data class Result(val tags: List<String>, val attached: Boolean)

    @OptIn(ExperimentalComposeUiApi::class)
    private fun render(content: @Composable () -> Unit): Result {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val composeView = ComposeView(controller.get())
        val frameClock = BroadcastFrameClock()
        val dispatcher = StandardTestDispatcher()
        val uiContext = dispatcher + frameClock
        val recomposer = Recomposer(uiContext)
        val job = CoroutineScope(uiContext).launch { recomposer.runRecomposeAndApplyChanges() }
        val looper = shadowOf(Looper.getMainLooper())
        try {
            composeView.setParentCompositionContext(recomposer)
            controller.get().setContentView(composeView)
            composeView.setContent { ShirohaQuizTheme(darkTheme = true) { Box { content() } } }
            val width = 393
            val height = 732
            repeat(5) {
                looper.idleFor(Duration.ofMillis(16))
                Snapshot.sendApplyNotifications()
                dispatcher.scheduler.runCurrent()
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)
                dispatcher.scheduler.runCurrent()
                looper.idle()
                composeView.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                )
                composeView.layout(0, 0, width, height)
                root(composeView)?.measureAndLayoutForTest()
            }
            val rootForTest = requireNotNull(root(composeView))
            val tags = flatten(rootForTest.semanticsOwner.rootSemanticsNode)
                .mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
            val attachedViews = collectAttached(composeView).count { it.isAttachedToWindow }
            return Result(tags, attachedViews > 0 && composeView.isAttachedToWindow)
        } finally {
            composeView.disposeComposition()
            recomposer.cancel()
            job.cancel()
            dispatcher.scheduler.runCurrent()
            controller.pause().stop().destroy()
        }
    }

    private fun collectAttached(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { collectAttached(view.getChildAt(it)) } else emptyList()

    private fun flatten(node: SemanticsNode): List<SemanticsNode> =
        listOf(node) + node.children.flatMap(::flatten)

    private fun root(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) root(view.getChildAt(index))?.let { return it }
        }
        return null
    }
}
