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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.theme.ShirohaQuizTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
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
 * Round 12：文档识别页的返回机制。
 *
 * 之前的实现只有页面最下方一个「返回」胶囊按钮：顶部没有标准返回栏，边缘侧滑（系统返回手势）
 * 没有任何拦截，直接把整个 App 退到桌面。这里锁住三件事：
 * 1. 顶部存在「返回」图标按钮；
 * 2. 点它触发 onBack；
 * 3. 系统返回被 BackHandler 吃掉，而不是退出应用。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class OcrScreenNavigationTest {

    @OptIn(ExperimentalComposeUiApi::class)
    private class Harness {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val composeView = ComposeView(controller.get())
        val frameClock = BroadcastFrameClock()
        val dispatcher = StandardTestDispatcher()
        val looper = shadowOf(Looper.getMainLooper())
        val recomposer = Recomposer(dispatcher + frameClock)
        val job = CoroutineScope(dispatcher + frameClock).launch { recomposer.runRecomposeAndApplyChanges() }

        fun mount(content: @Composable () -> Unit) {
            QuizRepository.init(controller.get())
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
            repeat(3) {
                looper.idle()
                Snapshot.sendApplyNotifications()
                dispatcher.scheduler.runCurrent()
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)
                dispatcher.scheduler.runCurrent()
            }
        }

        fun semantics(): SemanticsNode =
            requireNotNull(requireNotNull(root(composeView)).semanticsOwner.rootSemanticsNode)

        fun dispose() {
            composeView.disposeComposition()
            recomposer.cancel()
            job.cancel()
            dispatcher.scheduler.runCurrent()
            controller.pause().stop().destroy()
            QuizRepository.resetForTesting()
        }

        private fun root(view: View): RootForTest? {
            if (view is RootForTest) return view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) root(view.getChildAt(index))?.let { return it }
            }
            return null
        }
    }

    private fun flatten(node: SemanticsNode): List<SemanticsNode> =
        listOf(node) + node.children.flatMap(::flatten)

    @Test
    fun hasTopBarTitleQueueSectionAndBackButton() {
        var backPressed = false
        val harness = Harness()
        try {
            harness.mount { DocumentRecognitionScreen(onBack = { backPressed = true }, onUseResultForImport = {}) }
            val nodes = flatten(harness.semantics())
            val texts = nodes.flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
            assertTrue("顶部标题应为「文档识别」，实际：$texts", texts.any { it == "文档识别" })
            assertTrue("应出现待识别文件队列，实际：$texts", texts.any { it.contains("待识别文件队列") })

            val backNode = nodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { it.contains("返回") } == true
            }
            assertTrue("顶部必须有返回按钮", backNode != null)
            val click = backNode!!.config.getOrNull(SemanticsActions.OnClick)
            assertTrue("返回按钮必须可点击", click != null)
            click!!.action?.invoke()
            assertTrue(backPressed)
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun systemBackIsInterceptedInsteadOfLeavingApp() {
        var backPressed = false
        val harness = Harness()
        try {
            harness.mount { DocumentRecognitionScreen(onBack = { backPressed = true }, onUseResultForImport = {}) }
            assertFalse("尚未返回时不应触发", backPressed)
            harness.controller.get().onBackPressedDispatcher.onBackPressed()
            harness.looper.idle()
            assertTrue("系统返回必须被页面吃掉", backPressed)
            assertFalse("不应把 Activity 退到 finish", harness.controller.get().isFinishing)
        } finally {
            harness.dispose()
        }
    }
}
