// Round 12.2：ImportScreen 拆分出的对话框与沉浸核对覆盖层。
package com.yiqiu.shirohaquiz.ui.screens

import com.yiqiu.shirohaquiz.state.BankChapter

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.ai.AiRefactorResult
import com.yiqiu.shirohaquiz.ai.AiAnalysisSuggestion
import com.yiqiu.shirohaquiz.ai.AiReviewSuggestion
import com.yiqiu.shirohaquiz.ai.ShirohaAiClient
import com.yiqiu.shirohaquiz.document.DocumentImportDraft
import com.yiqiu.shirohaquiz.importer.model.ImportDiagnostics
import com.yiqiu.shirohaquiz.importer.model.ImportResult
import com.yiqiu.shirohaquiz.importer.model.ImportWarning
import com.yiqiu.shirohaquiz.importer.model.ClozeSupport
import com.yiqiu.shirohaquiz.importer.model.MultiBlankSupport
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.importer.assets.QuestionImageBinder
import com.yiqiu.shirohaquiz.importer.assets.QuestionImportAssetExtractor
import com.yiqiu.shirohaquiz.document.DocumentImageBinding
import com.yiqiu.shirohaquiz.document.DocumentRecognitionManager
import com.yiqiu.shirohaquiz.document.DocumentImportTarget
import com.yiqiu.shirohaquiz.importer.model.WarningLevel
import com.yiqiu.shirohaquiz.importer.parser.QuizImportParser
import com.yiqiu.shirohaquiz.importer.parser.TextImportDecoder
import com.yiqiu.shirohaquiz.importer.validate.ImportValidator
import com.yiqiu.shirohaquiz.state.DEFAULT_BANK_GROUP_NAME
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.components.ActionPillButton
import com.yiqiu.shirohaquiz.ui.components.AiAnalysisFillPanel
import com.yiqiu.shirohaquiz.R
import com.yiqiu.shirohaquiz.ui.components.GlassCard
import com.yiqiu.shirohaquiz.ui.components.LoadingIllustration
import com.yiqiu.shirohaquiz.ui.components.ClozeAnswerEditor
import com.yiqiu.shirohaquiz.ui.components.MultiBlankAnswerEditor
import com.yiqiu.shirohaquiz.ui.components.NoticeCard
import com.yiqiu.shirohaquiz.ui.components.QuestionImagesBlock
import com.yiqiu.shirohaquiz.ui.components.ShirohaDangerConfirmDialog
import com.yiqiu.shirohaquiz.ui.components.ShirohaHeader
import com.yiqiu.shirohaquiz.ui.components.StatusChip
import com.yiqiu.shirohaquiz.ui.components.shirohaNoRippleClickable
import com.yiqiu.shirohaquiz.ui.theme.ShirohaColors
import com.yiqiu.shirohaquiz.ui.theme.ShirohaDimens
import com.yiqiu.shirohaquiz.ui.theme.ShirohaMotion
import com.yiqiu.shirohaquiz.ui.theme.ShirohaRadius
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing
import com.yiqiu.shirohaquiz.BuildConfig
import com.yiqiu.shirohaquiz.ui.components.MathText
import com.yiqiu.shirohaquiz.ui.text.LatexSegmenter
import com.yiqiu.shirohaquiz.ui.util.bankDisplayPath
import androidx.compose.ui.res.painterResource
import com.yiqiu.shirohaquiz.core.anki.AnkiDeckPreview
import com.yiqiu.shirohaquiz.core.anki.AnkiImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt


@Composable
internal fun AnkiPreviewDialog(ui: ImportUiState, actions: ImportActions) {
    val preview = ui.ankiPreview ?: return
        AlertDialog(
            onDismissRequest = { ui.ankiPreview = null },
            title = { Text("导入 Anki 卡组") },
            text = {
                Column {
                    Text("卡组：${preview.deckName}")
                    Text("题目：${preview.questionCount} 题")
                    Text("媒体：${preview.mediaCount} 个")
                    if (preview.fieldNames.size > 1) {
                        Text("字段映射：第 1 个字段 → 题干，其余字段 → 解析")
                    }
                    if (preview.skippedNotes > 0) {
                        Text("有 ${preview.skippedNotes} 条笔记字段为空，将被跳过。")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = preview.questionCount > 0 && !ui.isImportBusy,
                    onClick = {
                        val source = ui.ankiPickedFile
                        ui.ankiPreview = null
                        if (source == null) return@TextButton
                        ui.isImportBusy = true
                        ui.busyText = "正在写入 Anki 卡组……"
                        actions.scope.launch {
                            val outcome = withContext(Dispatchers.IO) {
                                runCatching {
                                    AnkiImporter.importIntoBank(
                                        actions.context,
                                        source,
                                        File(actions.context.filesDir, "anki_media").apply { mkdirs() }
                                    )
                                }
                            }
                            ui.isImportBusy = false
                            outcome.onSuccess {
                                ui.statusText = "已导入「${it.deckName}」：${it.questionCount} 题。"
                                ui.isStatusWarn = false
                            }
                            outcome.onFailure {
                                ui.statusText = "写入失败：${it.message ?: "未知错误"}"
                                ui.isStatusWarn = true
                            }
                        }
                    }
                ) { Text("确认导入") }
            },
            dismissButton = {
                TextButton(onClick = { ui.ankiPreview = null }) { Text("取消") }
            }
        )
}

@Composable
internal fun AiTaskSheetDialogHost(ui: ImportUiState, actions: ImportActions) {
    val aiTaskSheetMode = ui.aiTaskSheetModeName?.let { name: String ->
        runCatching { AiImportTaskMode.valueOf(name) }.getOrNull()
    }
    if (aiTaskSheetMode != null) {
        val selectedScope = runCatching { AiImportScope.valueOf(ui.aiTaskScopeName) }
            .getOrDefault(AiImportScope.CURRENT_FILTER)
        val currentFilter = if (ui.previewOnlyAnomaly) ReviewFilter.ANOMALY else reviewFilterFromName(ui.reviewFilterName)
        val currentWarnings = ui.importResult?.warnings.orEmpty()
        val processedIds = when (aiTaskSheetMode) {
            AiImportTaskMode.REVIEW -> ui.aiReviewedQuestionIds.toSet()
            AiImportTaskMode.ANALYSIS -> ui.aiAnalyzedQuestionIds.toSet()
        }
        fun eligibleFor(scope: AiImportScope): List<Question> {
            val scoped = aiImportScopeQuestions(
                mode = aiTaskSheetMode,
                scope = scope,
                questions = ui.editableQuestions,
                warnings = currentWarnings,
                currentFilter = currentFilter,
                currentIndex = ui.reviewIndex,
                customStart = ui.aiTaskRangeStart,
                customEnd = ui.aiTaskRangeEnd,
                aiSuggestions = ui.aiReviewSuggestions,
                aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds
            )
            return if (ui.aiTaskSkipProcessed) scoped.filterNot { it.id in processedIds } else scoped
        }
        val scopeCounts = AiImportScope.values().associateWith { scope -> eligibleFor(scope).size }
        val selectedEligibleQuestions = eligibleFor(selectedScope)
        val requestedTotal = when (ui.aiTaskTotalChoice) {
            10, 20, 50 -> ui.aiTaskTotalChoice
            else -> ui.aiTaskCustomTotal
        }.coerceAtLeast(1)
        val plannedCount = requestedTotal.coerceAtMost(selectedEligibleQuestions.size)
        val batchSize = aiImportBatchSize(aiTaskSheetMode)
        val estimatedBatches = if (plannedCount == 0) 0 else (plannedCount + batchSize - 1) / batchSize
        val currentFilterLabel = reviewFilterLabel(currentFilter)
        val selectedScopeLabel = aiImportScopeLabel(
            mode = aiTaskSheetMode,
            scope = selectedScope,
            currentFilterLabel = currentFilterLabel,
            customStart = ui.aiTaskRangeStart,
            customEnd = ui.aiTaskRangeEnd
        )

        AiImportRangeSheet(
            mode = aiTaskSheetMode,
            selectedScope = selectedScope,
            scopeCounts = scopeCounts,
            currentFilterLabel = currentFilterLabel,
            customRangeStart = ui.aiTaskRangeStart,
            customRangeEnd = ui.aiTaskRangeEnd,
            skipProcessed = ui.aiTaskSkipProcessed,
            totalChoice = ui.aiTaskTotalChoice,
            customTotal = ui.aiTaskCustomTotal,
            eligibleCount = selectedEligibleQuestions.size,
            plannedCount = plannedCount,
            estimatedBatches = estimatedBatches,
            batchSize = batchSize,
            onScopeChange = { scope ->
                if (scope == AiImportScope.CUSTOM_RANGE) {
                    ui.aiRangeStartInput = ui.aiTaskRangeStart.toString()
                    ui.aiRangeEndInput = ui.aiTaskRangeEnd.toString()
                    ui.aiDialogError = null
                    ui.showAiCustomRangeDialog = true
                } else {
                    ui.aiTaskScopeName = scope.name
                }
            },
            onSkipProcessedChange = { ui.aiTaskSkipProcessed = it },
            onTotalChoiceChange = { choice ->
                if (choice == AI_CUSTOM_TOTAL_CHOICE) {
                    ui.aiCustomTotalInput = ui.aiTaskCustomTotal.coerceAtMost(selectedEligibleQuestions.size.coerceAtLeast(1)).toString()
                    ui.aiDialogError = null
                    ui.showAiCustomTotalDialog = true
                } else {
                    ui.aiTaskTotalChoice = choice
                }
            },
            onDismiss = { ui.aiTaskSheetModeName = null },
            onStart = {
                if (plannedCount > 0) {
                    val plannedQuestions = selectedEligibleQuestions.take(plannedCount)
                    ui.aiTaskSheetModeName = null
                    actions.launchAiBatch(aiTaskSheetMode, plannedQuestions, selectedScopeLabel, null)
                }
            }
        )
    }
}

@Composable
internal fun AiCustomTotalDialogHost(ui: ImportUiState, actions: ImportActions) {
    val aiTaskSheetMode = ui.aiTaskSheetModeName?.let { name: String ->
        runCatching { AiImportTaskMode.valueOf(name) }.getOrNull()
    }
    if (ui.showAiCustomTotalDialog) {
        val mode = aiTaskSheetMode
        val selectedScope = runCatching { AiImportScope.valueOf(ui.aiTaskScopeName) }
            .getOrDefault(AiImportScope.CURRENT_FILTER)
        val currentFilter = if (ui.previewOnlyAnomaly) ReviewFilter.ANOMALY else reviewFilterFromName(ui.reviewFilterName)
        val currentWarnings = ui.importResult?.warnings.orEmpty()
        val processedIds = when (mode) {
            AiImportTaskMode.REVIEW -> ui.aiReviewedQuestionIds.toSet()
            AiImportTaskMode.ANALYSIS -> ui.aiAnalyzedQuestionIds.toSet()
            null -> emptySet()
        }
        val maxCount = if (mode == null) 0 else {
            aiImportScopeQuestions(
                mode = mode,
                scope = selectedScope,
                questions = ui.editableQuestions,
                warnings = currentWarnings,
                currentFilter = currentFilter,
                currentIndex = ui.reviewIndex,
                customStart = ui.aiTaskRangeStart,
                customEnd = ui.aiTaskRangeEnd,
                aiSuggestions = ui.aiReviewSuggestions,
                aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds
            ).let { questions: List<Question> ->
                if (ui.aiTaskSkipProcessed) questions.count { question: Question -> question.id !in processedIds } else questions.size
            }
        }
        AiNumberInputDialog(
            title = "自定义处理数量",
            message = "本次处理多少题？当前范围内可处理 $maxCount 题。",
            value = ui.aiCustomTotalInput,
            label = "处理题数",
            error = ui.aiDialogError,
            onValueChange = {
                ui.aiCustomTotalInput = it.filter { ch -> ch.isDigit() }.take(6)
                ui.aiDialogError = null
            },
            onDismiss = {
                ui.showAiCustomTotalDialog = false
                ui.aiDialogError = null
            },
            onConfirm = {
                val value = ui.aiCustomTotalInput.toIntOrNull()
                when {
                    maxCount <= 0 -> ui.aiDialogError = "当前范围没有可处理题目。"
                    value == null || value < 1 -> ui.aiDialogError = "请输入不少于1的整数。"
                    value > maxCount -> ui.aiDialogError = "不能超过当前可处理的 $maxCount 题。"
                    else -> {
                        ui.aiTaskCustomTotal = value
                        ui.aiTaskTotalChoice = AI_CUSTOM_TOTAL_CHOICE
                        ui.showAiCustomTotalDialog = false
                        ui.aiDialogError = null
                    }
                }
            }
        )
    }
}

@Composable
internal fun AiCustomRangeDialogHost(ui: ImportUiState) {
    if (ui.showAiCustomRangeDialog) {
        AiRangeInputDialog(
            startValue = ui.aiRangeStartInput,
            endValue = ui.aiRangeEndInput,
            maxQuestionCount = ui.editableQuestions.size,
            error = ui.aiDialogError,
            onStartValueChange = {
                ui.aiRangeStartInput = it.filter { ch -> ch.isDigit() }.take(6)
                ui.aiDialogError = null
            },
            onEndValueChange = {
                ui.aiRangeEndInput = it.filter { ch -> ch.isDigit() }.take(6)
                ui.aiDialogError = null
            },
            onDismiss = {
                ui.showAiCustomRangeDialog = false
                ui.aiDialogError = null
            },
            onConfirm = {
                val start = ui.aiRangeStartInput.toIntOrNull()
                val end = ui.aiRangeEndInput.toIntOrNull()
                when {
                    ui.editableQuestions.isEmpty() -> ui.aiDialogError = "当前没有可选择的题目。"
                    start == null || end == null -> ui.aiDialogError = "请输入完整的起始题和结束题。"
                    start !in 1..ui.editableQuestions.size || end !in 1..ui.editableQuestions.size -> {
                        ui.aiDialogError = "范围必须在1～${ui.editableQuestions.size}之间。"
                    }
                    start > end -> ui.aiDialogError = "起始题不能大于结束题。"
                    else -> {
                        ui.aiTaskRangeStart = start
                        ui.aiTaskRangeEnd = end
                        ui.aiTaskScopeName = AiImportScope.CUSTOM_RANGE.name
                        ui.showAiCustomRangeDialog = false
                        ui.aiDialogError = null
                    }
                }
            }
        )
    }
}

@Composable
internal fun AiConfigPromptDialogHost(ui: ImportUiState, actions: ImportActions) {
    if (ui.showAiConfigPrompt) {
        AlertDialog(
            onDismissRequest = { ui.showAiConfigPrompt = false },
            title = { Text("需要配置 AI 接口") },
            text = { Text("请先在 我的 → AI 设置 中配置接口。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        ui.showAiConfigPrompt = false
                        actions.onOpenPreference()
                    }
                ) {
                    Text("去配置")
                }
            },
            dismissButton = {
                TextButton(onClick = { ui.showAiConfigPrompt = false }) {
                    Text("稍后再说")
                }
            }
        )
    }
}

/**
 * 沉浸式单题编辑覆盖层。返回 true 表示本帧由覆盖层接管界面。
 */
@Composable
internal fun ReviewEditOverlay(ui: ImportUiState, actions: ImportActions): Boolean {
    val editingReviewIndex = ui.reviewEditingIndex
    if (ui.reviewMode && ui.importResult != null && editingReviewIndex != null && ui.editableQuestions.isNotEmpty()) {
        BackHandler {
            ui.reviewEditingIndex = null
            if (ui.reviewEditFromFilterList) {
                ui.reviewFilterListFocusTick += 1
            }
            ui.reviewEditFromFilterList = false
        }
        val safeEditingIndex = editingReviewIndex.coerceIn(0, ui.editableQuestions.lastIndex)
        val editingQuestion = ui.editableQuestions[safeEditingIndex]
        ReviewQuestionEditScreen(
            question = editingQuestion,
            questionIndex = safeEditingIndex,
            totalCount = ui.editableQuestions.size,
            questionWarnings = warningsForQuestion(editingQuestion, ui.importResult?.warnings.orEmpty()),
            questionAiSuggestions = ui.aiReviewSuggestions.filter { it.questionId == editingQuestion.id && isActionableAiSuggestion(it) },
            aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
            aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
            aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds,
            onQuestionChange = { question ->
                actions.syncEditableQuestions(
                    ui.editableQuestions.mapIndexed { currentIndex, item ->
                        if (currentIndex == safeEditingIndex) question else item
                    }
                )
            },
            onApplyAiSuggestion = { suggestion ->
                val currentQuestion = ui.editableQuestions.getOrNull(safeEditingIndex)
                if (currentQuestion != null && canApplyAiSuggestion(suggestion)) {
                    val nextQuestion = applyAiReviewSuggestion(currentQuestion, suggestion)
                    val nextQuestions = ui.editableQuestions.mapIndexed { currentIndex, item ->
                        if (currentIndex == safeEditingIndex) nextQuestion else item
                    }
                    val baseWarnings = ui.importResult?.warnings.orEmpty().filterNot { warning ->
                        isAiImportWarning(warning) && aiWarningBelongsToQuestion(warning, currentQuestion)
                    }
                    actions.syncEditableQuestionsWithWarnings(nextQuestions, baseWarnings)
                    ui.aiReviewSuggestions = ui.aiReviewSuggestions.filterNot { it.questionId == suggestion.questionId }
                    ui.statusText = "已采纳 1 条 AI 核对建议，保存题库前仍可继续人工调整。"
                    ui.isStatusWarn = false
                }
            },
            onDeleteQuestion = { actions.deleteReviewQuestionAt(safeEditingIndex) },
            onBack = {
                ui.reviewEditingIndex = null
                if (ui.reviewEditFromFilterList) {
                    ui.reviewFilterListFocusTick += 1
                }
                ui.reviewEditFromFilterList = false
            }
        )
        return true
    }
    return false
}

/**
 * 沉浸式核对列表覆盖层。返回 true 表示本帧由覆盖层接管界面。
 */
@Composable
internal fun ReviewListOverlay(ui: ImportUiState, actions: ImportActions): Boolean {
    if (ui.reviewMode && ui.importResult != null) {
        BackHandler {
            ui.reviewEditingIndex = null
            ui.reviewMode = false
        }
        val warnings = ui.importResult?.warnings.orEmpty()
        val reviewFilter = reviewFilterFromName(ui.reviewFilterName)
        NativeQuestionReviewScreen(
            questions = ui.editableQuestions,
            warnings = warnings,
            aiSuggestions = ui.aiReviewSuggestions,
            aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
            aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
            aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds,
            filter = reviewFilter,
            currentIndex = ui.reviewIndex.coerceIn(0, (ui.editableQuestions.size - 1).coerceAtLeast(0)),
            focusFilterListTick = ui.reviewFilterListFocusTick,
            onFilterChange = { filter ->
                ui.reviewFilterName = filter.name
                firstMatchingQuestionIndex(
                    questions = ui.editableQuestions,
                    warnings = warnings,
                    aiSuggestions = ui.aiReviewSuggestions,
                    aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                    aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                    aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds,
                    filter = filter
                )?.let { ui.reviewIndex = it }
            },
            onIndexChange = { index ->
                if (ui.editableQuestions.isNotEmpty()) {
                    ui.reviewIndex = index.coerceIn(0, ui.editableQuestions.lastIndex)
                }
            },
            onQuestionChange = { index, question ->
                actions.syncEditableQuestions(
                    ui.editableQuestions.mapIndexed { currentIndex, item ->
                        if (currentIndex == index) question else item
                    }
                )
            },
            onApplyAiSuggestion = { index, suggestion ->
                val currentQuestion = ui.editableQuestions.getOrNull(index)
                if (currentQuestion != null && canApplyAiSuggestion(suggestion)) {
                    val nextQuestion = applyAiReviewSuggestion(currentQuestion, suggestion)
                    val nextQuestions = ui.editableQuestions.mapIndexed { currentIndex, item ->
                        if (currentIndex == index) nextQuestion else item
                    }
                    val baseWarnings = ui.importResult?.warnings.orEmpty().filterNot { warning ->
                        isAiImportWarning(warning) && aiWarningBelongsToQuestion(warning, currentQuestion)
                    }
                    actions.syncEditableQuestionsWithWarnings(nextQuestions, baseWarnings)
                    ui.aiReviewSuggestions = ui.aiReviewSuggestions.filterNot { it.questionId == suggestion.questionId }
                    ui.statusText = "已采纳 1 条 AI 核对建议，保存题库前仍可继续人工调整。"
                    ui.isStatusWarn = false
                }
            },
            onDeleteQuestion = { index -> actions.deleteReviewQuestionAt(index) },
            onEditQuestion = { index, focusFilterListOnBack ->
                if (ui.editableQuestions.isNotEmpty()) {
                    ui.reviewIndex = index.coerceIn(0, ui.editableQuestions.lastIndex)
                    ui.reviewEditingIndex = index.coerceIn(0, ui.editableQuestions.lastIndex)
                    ui.reviewEditFromFilterList = focusFilterListOnBack
                }
            },
            onBack = {
                ui.reviewEditingIndex = null
                ui.reviewMode = false
            }
        )
        return true
    }
    return false
}
