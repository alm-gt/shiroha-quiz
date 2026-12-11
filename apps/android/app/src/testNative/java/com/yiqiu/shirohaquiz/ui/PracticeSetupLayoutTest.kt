package com.yiqiu.shirohaquiz.ui

import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.BankChapter
import com.yiqiu.shirohaquiz.state.ChapterPracticeScope
import com.yiqiu.shirohaquiz.state.QuizBank
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.screens.PracticeScreen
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class PracticeSetupLayoutTest {
    @Test fun sequentialBatchChapterFitsTallPhoneContentArea() {
        assertChapterSetupFits(
            QuizRepository.PRACTICE_ORDER_SEQUENTIAL,
            QuizRepository.PRACTICE_MODE_BATCH,
            listOf("顺序刷题 · 批量做题", "起点", "每组")
        )
    }

    @Test fun randomInstantChapterFitsWithIllustrationAndBothSwitches() {
        assertChapterSetupFits(
            QuizRepository.PRACTICE_ORDER_RANDOM,
            QuizRepository.PRACTICE_MODE_INSTANT,
            listOf("随机抽题 · 即时反馈")
        )
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun assertChapterSetupFits(orderMode: String, practiceMode: String, modeLabels: List<String>) {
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
            QuizRepository.banks += QuizBank(
                id = "bank",
                name = "高等数学练习题库",
                chapters = listOf(BankChapter("chapter", "第二章 极限与连续")),
                questions = QuestionType.entries.map {
                    Question(type = it, question = "测试题", chapterId = "chapter")
                }
            )
            QuizRepository.activeBankId = "bank"
            val context = controller.get()
            QuizRepository.setPracticeBankScope(context, "bank")
            QuizRepository.setRememberPracticeSettingsEnabled(context, true)
            QuizRepository.rememberPracticeSettings(context, orderMode = orderMode, practiceMode = practiceMode)
            QuizRepository.setPracticeInlineAnswerSettingsEnabled(context, true)
            QuizRepository.setPracticeReciteModeEnabled(context, false)
            QuizRepository.setShirohaModeEnabled(context, true)
            QuizRepository.setPracticeBatchAutoNextEnabled(context, false)
            composeView.setParentCompositionContext(recomposer)
            controller.get().setContentView(composeView)
            composeView.setContent {
                ShirohaQuizTheme(darkTheme = true) {
                    Box { PracticeScreen(chapterSelection = ChapterPracticeScope("bank", "chapter")) }
                }
            }
            // App content area after status and navigation bars on a tall portrait window.
            val width = 393
            val height = 732
            repeat(5) {
                looper.idleFor(Duration.ofMillis(16))
                Snapshot.sendApplyNotifications()
                dispatcher.scheduler.runCurrent()
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000)
                dispatcher.scheduler.runCurrent()
                looper.idle()
                composeView.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
                composeView.layout(0, 0, width, height)
                root(composeView)?.measureAndLayoutForTest()
            }
            val semantics = requireNotNull(root(composeView)).semanticsOwner.rootSemanticsNode
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            val all = nodes(semantics)
            val scroll = all.mapNotNull { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) }.single()
            assertEquals(0f, scroll.maxValue(), 0f)
            val visible = all.filter { it.boundsInRoot.height > 0f && it.boundsInRoot.bottom <= height }
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
                .map { it.text }
            for (label in listOf("切换考试", "开始练习", "练习设置",
                "题型", "题量", "章节范围", "第二章 极限与连续") + modeLabels) {
                assertTrue("缺少可见入口：$label，实际文案：$visible", visible.any { label in it })
            }
            // 出题顺序 / 答题方式 / 自动切题等细项已收进「练习设置」抽屉，
            // 主面板只保留摘要行，因此这里校验页面级不变量：
            // 1) 抽屉外不再出现会被误触的开关文案；2) 摘要行与当前模式一致。
            assertTrue("抽屉外不展示即时判题开关", visible.none { "选后立即判题" in it })
            assertTrue("抽屉外不展示自动切题开关", visible.none { "选后自动切题" in it })
            assertTrue("应有可点开的练习设置入口", all.any { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { "练习设置" in it.text }
            })
            val expectsBatch = practiceMode == QuizRepository.PRACTICE_MODE_BATCH
            assertTrue("摘要行应反映当前答题方式", visible.any { (if (expectsBatch) "批量做题" else "即时反馈") in it })
        } finally {
            composeView.disposeComposition()
            recomposer.cancel()
            job.cancel()
            dispatcher.scheduler.runCurrent()
            controller.pause().stop().destroy()
            QuizRepository.resetForTesting()
        }
    }

    private fun root(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) root(view.getChildAt(index))?.let { return it }
        }
        return null
    }
}
