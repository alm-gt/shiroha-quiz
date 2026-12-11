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
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.QuizRepository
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
 * Round 4 路由回归：题库列表里**单击**一行，必须带着该行的 bankId 进入刷题模式，
 * 而不是「先切换当前题库」或「先进详情页」。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
class BankPracticeRoutingTest {

    private val questions = (1..3).map { index ->
        Question(
            id = "q$index",
            number = index.toString(),
            type = QuestionType.SINGLE,
            question = "路由测试题 $index",
            options = listOf(Option("A", "甲"), Option("B", "乙")),
            answer = listOf("A")
        )
    }

    @Test
    fun tappingBankRowOpensPracticeWithBankId() {
        var openedPracticeBankId: String? = null
        var openedDetailBankId: String? = null
        var expectedBankId: String? = null
        var activeBankIdAfterClick: String? = null
        val texts = render(prepare = { expectedBankId = QuizRepository.banks.firstOrNull()?.id }, content = {

            BankListScreen(
                onBack = {},
                onOpenQuestionSearch = {},
                onOpenBankDetail = { openedDetailBankId = it },
                onOpenImport = {},
                onOpenPractice = { openedPracticeBankId = it }
            )
        }) { root ->
            clickByText(root, "导航测试库")
            activeBankIdAfterClick = QuizRepository.activeBank()?.id
        }

        assertTrue("题库行应渲染出来，实际文案：$texts", texts.any { it.contains("导航测试库") })
        assertTrue("题库 id 应已生成", !expectedBankId.isNullOrBlank())
        assertEquals("单击题库行必须直达刷题模式", expectedBankId, openedPracticeBankId)
        assertEquals("单击不应进入详情页", null, openedDetailBankId)
        assertEquals("单击应同时把该题库设为当前题库", expectedBankId, activeBankIdAfterClick)
    }

    // ------------------------------------------------------------ 测试骨架

    @OptIn(ExperimentalComposeUiApi::class)
    private fun render(
        prepare: (android.content.Context) -> Unit = {},
        content: @Composable () -> Unit,
        afterLayout: (RootForTest) -> Unit = {}
    ): List<String> {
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
            QuizRepository.importBank(context, "导航测试库", questions)
            prepare(context)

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
            val rootForTest = requireNotNull(root(composeView))
            afterLayout(rootForTest)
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

    private fun flatten(node: SemanticsNode): List<SemanticsNode> =
        listOf(node) + node.children.flatMap(::flatten)

    /** 找到文案匹配且可点击的最内层节点并触发点击。 */
    private fun clickByText(rootForTest: RootForTest, label: String) {
        val candidates = flatten(requireNotNull(rootForTest.semanticsOwner?.rootSemanticsNode))
            .filter { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.contains(label) }
            }
        val clickable = candidates.firstOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick)?.action != null
        } ?: candidates.firstOrNull()
        requireNotNull(clickable) { "找不到可点击的「$label」节点" }
        val action = clickable.config.getOrNull(SemanticsActions.OnClick)?.action
        requireNotNull(action) { "「$label」节点不可点击" }
        action.invoke()
    }

    private fun root(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) root(view.getChildAt(index))?.let { return it }
        }
        return null
    }
}