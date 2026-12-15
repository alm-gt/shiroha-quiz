package com.yiqiu.shirohaquiz.ui.app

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
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.screens.ImportScreen
import com.yiqiu.shirohaquiz.ui.screens.ImportSourceDraft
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Round 12.2：ImportScreen 拆分后的可组合性 + 导入页进程级守护。
 *
 * 真机上的 VerifyError 是 ART 校验字节码时才抛的，且 Compose 编译器禁止在组合内 try/catch，
 * Robolectric 复现不了这条路径，因此这里锁两件可测的事：
 * 1. 拆分后的 ImportScreen 仍能把每个分区渲染出来（防止拆分时漏传状态导致内容消失）；
 * 2. 「打开中」标记能被正确写入 / 清除 / 消费（下次启动提示的依据）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class ImportScreenGuardTest {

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
            repeat(6) {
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
        }

        fun texts(): List<String> {
            val root = requireNotNull(requireNotNull(root(composeView)).semanticsOwner.rootSemanticsNode)
            return flatten(root).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }
        }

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

        private fun flatten(node: SemanticsNode): List<SemanticsNode> =
            listOf(node) + node.children.flatMap(::flatten)
    }

    @Test
    fun splitImportScreenStillRendersEverySection() {
        val harness = Harness()
        try {
            harness.mount {
                ImportScreen(
                    sourceDraft = ImportSourceDraft(),
                    onImportSaved = {},
                    onOpenPreference = {},
                    onOpenDocumentRecognition = {}
                )
            }
            val texts = harness.texts()
            assertTrue("顶部标题应渲染，实际：$texts", texts.any { it == "导入题库" })
            assertTrue("步骤条应渲染，实际：$texts", texts.any { it.contains("1 导入文件") })
            assertTrue("文件导入页签应渲染，实际：$texts", texts.any { it == "文件导入" })
            assertTrue("粘贴导入页签应渲染，实际：$texts", texts.any { it == "粘贴导入" })
            assertTrue("文件区应提示支持的格式，实际：$texts", texts.any { it.contains("docx") })
            assertTrue("空态应给出「开始解析」入口，实际：$texts", texts.any { it == "开始解析" })
            assertFalse("尚未解析时不应出现「核对与写入」卡片", texts.any { it.contains("核对与写入") })
        } finally {
            harness.dispose()
        }
    }

    @Test
    fun openingWithoutMarkOpenedIsReportedOnNextLaunch() {
        val context: android.content.Context = RuntimeEnvironment.getApplication()
        ImportCrashGuard.resetForTesting(context)
        try {
            assertFalse("干净状态下不应提示", ImportCrashGuard.consumeCrashNotice(context))
            ImportCrashGuard.markOpening(context)
            assertTrue("打开中却没走到 markOpened，应视为异常退出", ImportCrashGuard.consumeCrashNotice(context))
            assertEquals(1, ImportCrashGuard.failureCount(context))
            assertFalse("同一次异常只提示一次", ImportCrashGuard.consumeCrashNotice(context))
        } finally {
            ImportCrashGuard.resetForTesting(context)
        }
    }

    @Test
    fun openedSuccessfullyDoesNotReport() {
        val context: android.content.Context = RuntimeEnvironment.getApplication()
        ImportCrashGuard.resetForTesting(context)
        try {
            ImportCrashGuard.markOpening(context)
            ImportCrashGuard.markOpened(context)
            assertFalse("正常打开后不应提示", ImportCrashGuard.consumeCrashNotice(context))
        } finally {
            ImportCrashGuard.resetForTesting(context)
        }
    }
}
