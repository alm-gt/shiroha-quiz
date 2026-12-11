package com.yiqiu.shirohaquiz.ui.screens

import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import com.yiqiu.shirohaquiz.ui.components.MathText
import com.yiqiu.shirohaquiz.ui.theme.ShirohaQuizTheme
import com.yiqiu.shirohaquiz.ui.text.MATH_TEXT_SELECTABLE_TAG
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
 * Round 6 交互回归：题目文本必须能被长按选取。
 *
 * Compose 的文本选取由 [androidx.compose.foundation.text.selection.SelectionContainer] 提供，
 * 组件内部会给「这一段具体文本」打上 [MATH_TEXT_SELECTABLE_TAG]。
 * 因此断言：纯文本、富文本两条分支的每一段文本都自带可选区，且数量与文本段一一对应
 * （证明没有把整个页面/列表包进一个 SelectionContainer）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class MathTextSelectionTest {

    @Test
    fun plainTextIsWrappedInSelectionContainer() {
        val nodes = render {
            MathText(text = "这是一段可以长按选取的题干")
        }
        val tagged = nodes.filter { it.tag == MATH_TEXT_SELECTABLE_TAG }
        assertEquals(1, tagged.size)
        assertTrue(
            "可选区里应有可复制的文本",
            nodes.any { info -> info.texts.any { it.contains("长按选取") } }
        )
    }

    @Test
    fun eachParagraphHasItsOwnSelectionContainer() {
        val nodes = render {
            Column {
                MathText(text = "第一段文本")
                MathText(text = "第二段文本")
            }
        }
        val tagged = nodes.filter { it.tag == MATH_TEXT_SELECTABLE_TAG }
        assertEquals("每个文本组件各自包裹，不能合并成整页一个", 2, tagged.size)
    }

    @Test
    fun htmlRichTextIsAlsoSelectable() {
        val nodes = render {
            MathText(text = "题干含<b>加粗</b>与<i>斜体</i>")
        }
        val tagged = nodes.filter { it.tag == MATH_TEXT_SELECTABLE_TAG }
        assertEquals(1, tagged.size)
        assertTrue(nodes.any { info -> info.texts.any { it.contains("加粗") } })
    }

    // ------------------------------------------------------------ 测试骨架

    private data class NodeInfo(val tag: String?, val texts: List<String>)

    @OptIn(ExperimentalComposeUiApi::class)
    private fun render(content: @Composable () -> Unit): List<NodeInfo> {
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
            composeView.setContent {
                ShirohaQuizTheme(darkTheme = true) { Box { content() } }
            }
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
            val semantics = requireNotNull(root(composeView)).semanticsOwner.rootSemanticsNode
            return flatten(semantics).map { node ->
                NodeInfo(
                    tag = node.config.getOrNull(SemanticsProperties.TestTag),
                    texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                )
            }
        } finally {
            composeView.disposeComposition()
            recomposer.cancel()
            job.cancel()
            dispatcher.scheduler.runCurrent()
            controller.pause().stop().destroy()
        }
    }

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