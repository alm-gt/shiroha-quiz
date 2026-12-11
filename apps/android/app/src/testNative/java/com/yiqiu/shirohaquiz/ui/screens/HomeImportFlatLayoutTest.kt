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
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.BankChapter
import com.yiqiu.shirohaquiz.state.QuizBank
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.theme.ShirohaQuizTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/**
 * Round 3 扁平化回归：首页 / 导入页在 393×732 视口内不应出现边框卡片组成的宫格，
 * 且关键入口必须可见、可点。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class HomeImportFlatLayoutTest {

    @Test
    fun homeShowsFlatMetricsAndGroupedEntries() {
        val visible = renderAndCollectText { density ->
            HomeScreen(
                onGoImport = {},
                onGoPractice = {},
                onGoExam = {},
                onOpenBankList = {},
                onOpenBankDetail = {},
                onOpenWrongBook = {},
                onOpenFavorites = {},
                onOpenRecords = {}
            )
        }
        for (label in listOf(
            "首页", "继续练习", "模拟考试",
            "快捷入口", "错题本", "收藏夹", "题库管理", "学习记录"
        )) {
            assertTrue("缺少可见入口：$label，实际文案：$visible", visible.any { label in it })
        }
        // 宫格内的旧描述文案不应再出现（已改为分组列表）
        assertTrue("不应再出现宫格描述", visible.none { it == "复习错题" || it == "查看收藏" || it == "管理题库" })
        // Round 4：首屏的「今日学习状态」统计大模块已移除，只保留一行辅助文本
        assertTrue(
            "今日学习状态模块应已移除，实际文案：$visible",
            visible.none { it.contains("今日学习状态") || it.contains("今日练题") }
        )
        assertTrue(
            "应有一行当前题库/待复习的辅助信息，实际文案：$visible",
            visible.any { it.startsWith("当前：") }
        )
    }

    @Test
    fun importShowsFlatTabsAndPrimaryCta() {
        val visible = renderAndCollectText { density ->
            ImportScreen(
                sourceDraft = ImportSourceDraft(),
                onImportSaved = {},
                onOpenPreference = {},
                onOpenDocumentRecognition = {}
            )
        }
        for (label in listOf(
            "导入题库", "文件导入", "粘贴导入", "选择题库文件",
            "在线解析 PDF", "标准导入", "双文件导入", "开始解析"
        )) {
            assertTrue("缺少可见入口：$label，实际文案：$visible", visible.any { label in it })
        }
        // 步骤指示胶囊已删除，只保留一行说明
        assertTrue("步骤胶囊应已移除", visible.none { it == "1  导入文件" })
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun renderAndCollectText(content: @Composable (Any?) -> Unit): List<String> {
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
                name = "数学测试",
                chapters = listOf(BankChapter("chapter", "第一章 集合")),
                questions = QuestionType.entries.map {
                    Question(type = it, question = "测试题", chapterId = "chapter")
                }
            )
            QuizRepository.activeBankId = "bank"
            val context = controller.get()
            QuizRepository.setShirohaModeEnabled(context, true)
            composeView.setParentCompositionContext(recomposer)
            controller.get().setContentView(composeView)
            composeView.setContent {
                ShirohaQuizTheme(darkTheme = true) { Box { content(null) } }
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
            fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)
            return nodes(semantics)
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

    private fun root(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) root(view.getChildAt(index))?.let { return it }
        }
        return null
    }
}