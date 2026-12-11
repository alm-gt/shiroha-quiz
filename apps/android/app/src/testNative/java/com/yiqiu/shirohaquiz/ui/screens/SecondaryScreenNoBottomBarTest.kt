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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.theme.ShirohaQuizTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Round 5 导航回归：错题本这类二级页必须是沉浸式全屏，不能再挂着任何底栏 Tab。
 * 只断言「页面上根本不存在 练习 / 导入 这两个 Tab 文案」——底栏若被渲染，
 * 这两个标题就一定会出现在语义树里。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class SecondaryScreenNoBottomBarTest {

    private val questions = (1..2).map { index ->
        Question(
            id = "q$index",
            number = index.toString(),
            type = QuestionType.SINGLE,
            question = "底栏测试题 $index",
            options = listOf(Option("A", "甲"), Option("B", "乙")),
            answer = listOf("A")
        )
    }

    @Test
    fun wrongBookScreenHasNoLegacyTabs() {
        val texts = render {
            WrongBookScreen(onBack = {}, onGoPractice = {})
        }
        assertFalse("错题本不应再出现「练习」Tab，实际文案：$texts", texts.any { it.trim() == "练习" })
        assertFalse("错题本不应再出现「导入」Tab，实际文案：$texts", texts.any { it.trim() == "导入" })
        // 页面本身必须渲染出来（标题由 ShirohaHeader 提供）
        assertTrue("错题本页面未渲染，实际文案：$texts", texts.any { it.contains("错题") })
    }

    @Test
    fun favoriteScreenHasNoLegacyTabs() {
        val texts = render {
            FavoriteScreen(onBack = {}, onGoPractice = {})
        }
        assertFalse("收藏夹不应再出现「练习」Tab，实际文案：$texts", texts.any { it.trim() == "练习" })
        assertFalse("收藏夹不应再出现「导入」Tab，实际文案：$texts", texts.any { it.trim() == "导入" })
        assertTrue("收藏夹页面未渲染，实际文案：$texts", texts.any { it.contains("收藏") })
    }

    // ------------------------------------------------------------ 测试骨架

    @OptIn(ExperimentalComposeUiApi::class)
    private fun render(content: @Composable () -> Unit): List<String> {
        QuizRepository.resetForTesting()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val composeView = ComposeView(controller.get())
        val frameClock = BroadcastFrameClock()
        val dispatcher = StandardTestDispatcher()
        val uiContext = dispatcher + frameClock
        val recomposer = Recomposer(uiContext)
        val job = CoroutineScope(uiContext).launch { recomposer.runRecomposeAndApplyChanges() }
        val looper = shadowOf(Looper.getMainLooper())
        try {
            val context = controller.get()
            QuizRepository.init(context)
            QuizRepository.importBank(context, "底栏测试库", questions)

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
            repeat(3) {
                looper.idle()
                Snapshot.sendApplyNotifications()
                dispatcher.scheduler.runCurrent()
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)
                dispatcher.scheduler.runCurrent()
            }
            val semantics = requireNotNull(root(composeView)).semanticsOwner.rootSemanticsNode
            return flatten(semantics)
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }
        } finally {
            composeView.disposeComposition()
            recomposer.cancel()
            job.cancel()
            dispatcher.scheduler.runCurrent()
            controller.pause().stop().destroy()
            QuizRepository.resetForTesting()
        }
    }

    private fun flatten(node: androidx.compose.ui.semantics.SemanticsNode): List<androidx.compose.ui.semantics.SemanticsNode> =
        listOf(node) + node.children.flatMap(::flatten)

    private fun root(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) root(view.getChildAt(index))?.let { return it }
        }
        return null
    }
}