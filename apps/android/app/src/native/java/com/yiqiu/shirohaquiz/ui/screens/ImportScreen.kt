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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ImportScreen(
    sourceDraft: ImportSourceDraft,
    onImportSaved: () -> Unit,
    onOpenPreference: () -> Unit,
    onOpenDocumentRecognition: () -> Unit,
    ocrImportDraft: DocumentImportDraft? = null,
    onOcrImportDraftConsumed: (String) -> Unit = {}
) {
    // Round 12.2：状态收拢到 ImportUiState，动作收拢到 ImportActions，
    // 布局按分区拆到 ImportSections.kt / ImportDialogs.kt，
    // 避免单个 Composable 方法过大触发 ART verifier 拒绝（VerifyError）。
    val context = LocalContext.current
    val importScope = rememberCoroutineScope()
    val ui = remember(sourceDraft) { ImportUiState(sourceDraft) }
    val actions = remember { ImportActions() }
    actions.context = context
    actions.scope = importScope
    actions.onImportSaved = onImportSaved
    actions.onOpenPreference = onOpenPreference
    actions.onOpenDocumentRecognition = onOpenDocumentRecognition

    LaunchedEffect(ui.selectedFileName) {
        val defaultBankName = defaultImportBankName(ui.selectedFileName)
        if (ui.newBankName.isBlank() || ui.newBankName == "导入题库" || ui.newBankName == "未选择文件") {
            ui.newBankName = defaultBankName
        }
    }

    LaunchedEffect(ui.aiBatchState?.status) {
        while (
            ui.aiBatchState?.status == AiImportBatchStatus.RUNNING ||
            ui.aiBatchState?.status == AiImportBatchStatus.STOPPING
        ) {
            delay(1_000)
            ui.aiBatchState = ui.aiBatchState?.copy(
                elapsedSeconds = (ui.aiBatchState?.elapsedSeconds ?: 0) + 1
            )
        }
    }

    fun clearParsedResult(clearImages: Boolean = false) {
        ui.importedChapters = emptyList()
        ui.keepImportChapters = true
        ui.importResult = null
        ui.editableQuestions = emptyList()
        ui.reviewMode = false
        ui.reviewIndex = 0
        ui.reviewEditingIndex = null
        ui.reviewFilterName = ReviewFilter.ALL.name
        ui.previewOnlyAnomaly = false
        ui.aiReviewedQuestionIds = emptyList()
        ui.aiAnalyzedQuestionIds = emptyList()
        ui.aiAnalysisAppliedQuestionIds = emptyList()
        ui.aiReviewSuggestions = emptyList()
        ui.aiTaskSheetModeName = null
        ui.aiBatchState = null
        ui.aiStopRequested = false
        if (clearImages) { ui.importedImages = emptyList(); ui.importedImageAssignments = emptyMap(); ui.ocrImportActive = false }
    }

    LaunchedEffect(ocrImportDraft?.id) {
        val draft = ocrImportDraft ?: return@LaunchedEffect
        clearParsedResult()
        sourceDraft.accept(draft)
        val isAnswer = draft.target == DocumentImportTarget.ANSWERS
        if (isAnswer) {
            ui.answerTextEditorExpanded = draft.text.length <= LARGE_TEXT_PREVIEW_THRESHOLD
        } else {
            ui.rawTextEditorExpanded = draft.text.length <= LARGE_TEXT_PREVIEW_THRESHOLD
        }
        ui.statusText = if (isAnswer) {
            if (ui.rawText.isBlank()) "已接收在线 OCR 答案，请再选择题目文件或识别题目 PDF。"
            else "已接收在线 OCR 答案，题目原文已保留，请核对后开始双文件解析。"
        } else if (draft.hasImageReferences) {
            "已接收在线 OCR 文本和 ${draft.images.size} 张图片，请核对后解析，并在沉浸核对中检查图片归属。"
        } else {
            "已接收在线 OCR 文本，请核对后开始解析。"
        }
        ui.isStatusWarn = draft.hasImageReferences
        onOcrImportDraftConsumed(draft.id)
    }

    fun applyParsedResult(result: ImportResult) {
        val assigned = DocumentImageBinding.applyAssignments(result, ui.importedImages, ui.importedImageAssignments)
        val resultWithExtraWarnings = assigned.copy(
            warnings = refreshImportWarningsForQuestions(assigned.warnings, assigned.questions)
        )
        ui.importResult = resultWithExtraWarnings
        ui.editableQuestions = resultWithExtraWarnings.questions
        ui.reviewIndex = 0
        ui.reviewEditingIndex = null
        ui.reviewFilterName = ReviewFilter.ALL.name
        ui.aiReviewedQuestionIds = emptyList()
        ui.aiAnalyzedQuestionIds = emptyList()
        ui.aiAnalysisAppliedQuestionIds = emptyList()
        ui.aiReviewSuggestions = emptyList()
        ui.aiTaskSheetModeName = null
        ui.aiBatchState = null
        ui.aiStopRequested = false
        val hardCount = resultWithExtraWarnings.warnings.count { it.level == WarningLevel.ERROR }
        val softCount = resultWithExtraWarnings.warnings.count { it.level == WarningLevel.WARNING }
        ui.statusText = "已完成${if (ui.useDualImport) "双文件" else "原生"}解析：${resultWithExtraWarnings.questions.size} 题，硬错误 $hardCount 条，可确认提示 $softCount 条。"
        ui.isStatusWarn = hardCount > 0 || softCount > 0
    }

    fun syncEditableQuestions(
        nextQuestions: List<Question>,
        baseWarnings: List<ImportWarning> = ui.importResult?.warnings.orEmpty()
    ) {
        ui.editableQuestions = nextQuestions
        ui.importResult = ui.importResult?.copy(
            questions = nextQuestions,
            warnings = refreshImportWarningsForQuestions(baseWarnings, nextQuestions)
        )
    }

    fun openAiTaskSheet(mode: AiImportTaskMode) {
        if (!QuizRepository.isAiConfigured()) {
            ui.showAiConfigPrompt = true
            ui.statusText = "${mode.displayName}：请先在个人偏好 → AI 设置中配置接口。"
            ui.isStatusWarn = true
            return
        }
        val enabled = when (mode) {
            AiImportTaskMode.REVIEW -> QuizRepository.aiReviewEnabled
            AiImportTaskMode.ANALYSIS -> QuizRepository.aiAnalysisEnabled
        }
        if (!enabled) {
            ui.statusText = "${mode.displayName}未启用，请先在个人偏好 → AI 设置中开启。"
            ui.isStatusWarn = true
            return
        }
        if (ui.editableQuestions.isEmpty()) {
            ui.statusText = "${mode.displayName}：当前没有可处理的题目。"
            ui.isStatusWarn = true
            return
        }
        ui.aiTaskSheetModeName = mode.name
        ui.aiTaskScopeName = AiImportScope.CURRENT_FILTER.name
        ui.aiTaskTotalChoice = if (mode == AiImportTaskMode.REVIEW) 20 else 10
        ui.aiTaskCustomTotal = ui.aiTaskTotalChoice
        ui.aiTaskRangeStart = 1
        ui.aiTaskRangeEnd = ui.editableQuestions.size.coerceAtLeast(1)
        ui.aiTaskSkipProcessed = true
        ui.aiDialogError = null
    }

    fun launchAiBatch(
        mode: AiImportTaskMode,
        targetQuestions: List<Question>,
        scopeLabel: String,
        previousState: AiImportBatchState? = null
    ) {
        if (targetQuestions.isEmpty() || ui.isImportBusy) return
        val batchSize = aiImportBatchSize(mode)
        val overallTotal = previousState?.total ?: targetQuestions.size
        val initialCompleted = previousState?.completed ?: 0
        val initialGenerated = previousState?.generated ?: 0
        val initialMissing = previousState?.missing ?: 0
        val initialFailedBatches = previousState?.failedBatches ?: 0
        val initialElapsedSeconds = previousState?.elapsedSeconds ?: 0
        val totalBatches = ((overallTotal + batchSize - 1) / batchSize).coerceAtLeast(1)
        val completedBatches = initialCompleted / batchSize

        ui.aiStopRequested = false
        ui.isImportBusy = true
        ui.busyText = "${mode.displayName}处理中……"
        ui.statusText = ""
        ui.isStatusWarn = false
        ui.aiBatchState = AiImportBatchState(
            mode = mode,
            scopeLabel = scopeLabel,
            status = AiImportBatchStatus.RUNNING,
            total = overallTotal,
            completed = initialCompleted,
            generated = initialGenerated,
            missing = initialMissing,
            currentBatch = (completedBatches + 1).coerceAtMost(totalBatches),
            totalBatches = totalBatches,
            failedBatches = initialFailedBatches,
            elapsedSeconds = initialElapsedSeconds,
            pendingQuestionIds = targetQuestions.map { it.id },
            message = "正在发送第 ${(completedBatches + 1).coerceAtMost(totalBatches)} 批。"
        )

        importScope.launch {
            var currentQuestions = ui.editableQuestions
            var currentWarnings = ui.importResult?.warnings.orEmpty()
            var currentReviewSuggestions = ui.aiReviewSuggestions
            var currentReviewedIds = ui.aiReviewedQuestionIds
            var currentAnalyzedIds = ui.aiAnalyzedQuestionIds
            var currentAppliedIds = ui.aiAnalysisAppliedQuestionIds
            var completed = initialCompleted
            var generated = initialGenerated
            var missing = initialMissing
            var failedBatches = initialFailedBatches
            var pendingIds = targetQuestions.map { it.id }
            var terminalStatus = AiImportBatchStatus.COMPLETED
            var terminalMessage = ""

            targetQuestions.chunked(batchSize).forEachIndexed { localBatchIndex, batch ->
                if (terminalStatus != AiImportBatchStatus.COMPLETED) return@forEachIndexed
                val currentBatchNumber = (completedBatches + localBatchIndex + 1).coerceAtMost(totalBatches)
                ui.aiBatchState = ui.aiBatchState?.copy(
                    status = if (ui.aiStopRequested) AiImportBatchStatus.STOPPING else AiImportBatchStatus.RUNNING,
                    currentBatch = currentBatchNumber,
                    pendingQuestionIds = pendingIds,
                    message = "本批正在处理 ${batch.size} 题。"
                )

                val requestResult = runCatching {
                    withContext(Dispatchers.IO) {
                        when (mode) {
                            AiImportTaskMode.REVIEW -> AiImportBatchResponse.Review(
                                ShirohaAiClient.reviewQuestions(
                                apiBaseUrl = QuizRepository.aiApiBaseUrl,
                                apiKey = QuizRepository.aiApiKey,
                                modelName = QuizRepository.aiModelName,
                                questions = batch,
                                timeoutSeconds = QuizRepository.aiTimeoutSeconds
                                )
                            )
                            AiImportTaskMode.ANALYSIS -> AiImportBatchResponse.Analysis(
                                ShirohaAiClient.generateAnalysis(
                                apiBaseUrl = QuizRepository.aiApiBaseUrl,
                                apiKey = QuizRepository.aiApiKey,
                                modelName = QuizRepository.aiModelName,
                                questions = batch,
                                timeoutSeconds = QuizRepository.aiTimeoutSeconds
                                )
                            )
                        }
                    }
                }

                requestResult.onSuccess { response ->
                    when (response) {
                        is AiImportBatchResponse.Review -> {
                            val suggestions = response.suggestions
                            currentReviewSuggestions = mergeAiReviewSuggestions(currentReviewSuggestions, suggestions, batch)
                            val aiWarnings = suggestionsToImportWarnings(suggestions, currentQuestions)
                            currentWarnings = mergeAiWarnings(
                                currentWarnings = currentWarnings,
                                aiWarnings = aiWarnings,
                                processedQuestions = batch
                            )
                            currentReviewedIds = (currentReviewedIds + batch.map { it.id }).distinct()
                            ui.aiReviewSuggestions = currentReviewSuggestions
                            ui.aiReviewedQuestionIds = currentReviewedIds
                            ui.importResult = ui.importResult?.copy(
                                questions = currentQuestions,
                                warnings = currentWarnings
                            )
                            generated += aiWarnings.size
                            ui.previewOnlyAnomaly = aiWarnings.isNotEmpty() || ui.previewOnlyAnomaly
                        }
                        is AiImportBatchResponse.Analysis -> {
                            val suggestions = response.suggestions
                            val suggestionMap = suggestions.associateBy { it.questionId }
                            val appliedIds = mutableListOf<String>()
                            currentQuestions = currentQuestions.map { question ->
                                val suggestion = suggestionMap[question.id]
                                if (suggestion != null && shouldApplyAiAnalysis(question) && suggestion.analysis.trim().isNotBlank()) {
                                    appliedIds += question.id
                                    applyAiAnalysisSuggestion(question, suggestion.analysis)
                                } else {
                                    question
                                }
                            }
                            currentAnalyzedIds = (currentAnalyzedIds + batch.map { it.id }).distinct()
                            currentAppliedIds = (currentAppliedIds + appliedIds).distinct()
                            currentWarnings = refreshImportWarningsForQuestions(currentWarnings, currentQuestions)
                            ui.editableQuestions = currentQuestions
                            ui.importResult = ui.importResult?.copy(
                                questions = currentQuestions,
                                warnings = currentWarnings
                            )
                            ui.aiAnalyzedQuestionIds = currentAnalyzedIds
                            ui.aiAnalysisAppliedQuestionIds = currentAppliedIds
                            generated += appliedIds.size
                            missing += (batch.size - appliedIds.size).coerceAtLeast(0)
                        }
                    }
                    completed += batch.size
                    pendingIds = pendingIds.drop(batch.size)
                    ui.aiBatchState = ui.aiBatchState?.copy(
                        completed = completed,
                        generated = generated,
                        missing = missing,
                        failedBatches = failedBatches,
                        pendingQuestionIds = pendingIds,
                        message = "第 $currentBatchNumber/$totalBatches 批已完成。"
                    )
                    if (ui.aiStopRequested && pendingIds.isNotEmpty()) {
                        terminalStatus = AiImportBatchStatus.STOPPED
                        terminalMessage = "已按要求停止后续批次，已完成结果全部保留。"
                    }
                }.onFailure { error ->
                    failedBatches += 1
                    terminalStatus = AiImportBatchStatus.FAILED
                    terminalMessage = error.message ?: "请检查接口配置"
                    ui.aiBatchState = ui.aiBatchState?.copy(
                        failedBatches = failedBatches,
                        pendingQuestionIds = pendingIds,
                        message = "当前批次请求失败：$terminalMessage"
                    )
                }
            }

            val finalStatus = when {
                terminalStatus == AiImportBatchStatus.FAILED -> AiImportBatchStatus.FAILED
                terminalStatus == AiImportBatchStatus.STOPPED -> AiImportBatchStatus.STOPPED
                pendingIds.isEmpty() -> AiImportBatchStatus.COMPLETED
                else -> AiImportBatchStatus.STOPPED
            }
            val finalMessage = when (finalStatus) {
                AiImportBatchStatus.COMPLETED -> "本次计划已全部处理完成。"
                AiImportBatchStatus.STOPPED -> terminalMessage.ifBlank { "已停止后续批次，已完成结果全部保留。" }
                AiImportBatchStatus.FAILED -> "请求失败：${terminalMessage.ifBlank { "请检查接口配置" }}"
                else -> terminalMessage
            }
            ui.aiBatchState = ui.aiBatchState?.copy(
                status = finalStatus,
                completed = completed,
                generated = generated,
                missing = missing,
                failedBatches = failedBatches,
                pendingQuestionIds = pendingIds,
                message = finalMessage
            )
            ui.statusText = when (mode) {
                AiImportTaskMode.REVIEW -> when (finalStatus) {
                    AiImportBatchStatus.COMPLETED -> "AI 核对完成：已处理 $completed 题，生成 $generated 条建议。"
                    AiImportBatchStatus.STOPPED -> "AI 核对已停止：已完成 $completed/$overallTotal 题，已完成结果全部保留。"
                    AiImportBatchStatus.FAILED -> "AI 核对失败：已完成 $completed/$overallTotal 题，${terminalMessage.ifBlank { "请检查接口配置" }}。"
                    else -> ""
                }
                AiImportTaskMode.ANALYSIS -> when (finalStatus) {
                    AiImportBatchStatus.COMPLETED -> "AI 补解析完成：已处理 $completed 题，成功写入 $generated 题，未写入 $missing 题。"
                    AiImportBatchStatus.STOPPED -> "AI 补解析已停止：已完成 $completed/$overallTotal 题，已完成结果全部保留。"
                    AiImportBatchStatus.FAILED -> "AI 补解析失败：已完成 $completed/$overallTotal 题，${terminalMessage.ifBlank { "请检查接口配置" }}。"
                    else -> ""
                }
            }
            ui.isStatusWarn = finalStatus == AiImportBatchStatus.FAILED ||
                (mode == AiImportTaskMode.REVIEW && generated > 0)
            ui.isImportBusy = false
            ui.busyText = ""
            ui.aiStopRequested = false
        }
    }

    fun continueAiBatch(state: AiImportBatchState) {
        val pendingQuestions = state.pendingQuestionIds.mapNotNull { id ->
            ui.editableQuestions.firstOrNull { it.id == id }
        }
        if (pendingQuestions.isEmpty()) {
            ui.statusText = "${state.mode.displayName}：没有可继续处理的题目。"
            ui.isStatusWarn = false
            ui.aiBatchState = state.copy(status = AiImportBatchStatus.COMPLETED, message = "没有剩余题目。")
            return
        }
        launchAiBatch(
            mode = state.mode,
            targetQuestions = pendingQuestions,
            scopeLabel = state.scopeLabel,
            previousState = state
        )
    }

    if (ui.rawFullEditorMode) {
        BackHandler { ui.rawFullEditorMode = false }
        FullImportTextEditorScreen(
            title = if (ui.useDualImport) "编辑题目文本" else "编辑原始文本",
            value = ui.rawText,
            placeholder = "把标准题库文本粘贴到这里，或通过文件导入后在这里调整。",
            onValueChange = {
                ui.rawText = it
                if (ui.importResult != null || ui.editableQuestions.isNotEmpty() || ui.reviewMode || ui.importedImages.isNotEmpty()) {
                    clearParsedResult(clearImages = true)
                }
            },
            onBack = { ui.rawFullEditorMode = false }
        )
        return
    }

    if (ui.answerFullEditorMode) {
        BackHandler { ui.answerFullEditorMode = false }
        FullImportTextEditorScreen(
            title = "编辑答案文本",
            value = ui.answerText,
            placeholder = "粘贴答案文本，或通过上方按钮选择答案文件。",
            onValueChange = {
                ui.answerText = it
                if (ui.importResult != null || ui.editableQuestions.isNotEmpty() || ui.reviewMode) {
                    clearParsedResult()
                }
            },
            onBack = { ui.answerFullEditorMode = false }
        )
        return
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || ui.isImportBusy) return@rememberLauncherForActivityResult
        ui.selectedFileName = queryFileName(context, uri)
        val fileSizeCheck = checkImportFileSize(context, uri, ui.selectedFileName)
        if (fileSizeCheck.blockMessage != null) {
            ui.statusText = fileSizeCheck.blockMessage
            ui.isStatusWarn = true
            return@rememberLauncherForActivityResult
        }
        ui.isImportBusy = true
        ui.busyText = "正在读取题库文件……"
        ui.statusText = fileSizeCheck.warnMessage ?: "正在读取：${ui.selectedFileName}"
        ui.isStatusWarn = fileSizeCheck.warnMessage != null
        clearParsedResult(clearImages = true)
        importScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    readImportedContent(context, uri, ui.selectedFileName)
                }
            }
            ui.isImportBusy = false
            when (val decodeResult = result.getOrElse {
                QuestionImportAssetExtractor.DecodeResult.Failure("文件无法读取，可能已损坏或没有访问权限。")
            }) {
                is QuestionImportAssetExtractor.DecodeResult.Success -> {
                    val content = decodeResult.content
                    if (content.text.isBlank()) {
                        ui.statusText = "已读取文件，但没有发现可用文本内容。请确认文档不是空白、扫描图片或旧版 xls。"
                        ui.isStatusWarn = true
                    } else {
                        ui.rawText = content.text
                        ui.importedImages = content.images
                        ui.rawTextEditorExpanded = content.text.length <= LARGE_TEXT_PREVIEW_THRESHOLD
                        ui.statusText = if (content.images.isNotEmpty()) {
                            "已读取：${ui.selectedFileName}，含 ${content.images.size} 张图片。"
                        } else {
                            "已读取：${ui.selectedFileName}。"
                        }
                        if (content.warnings.isNotEmpty()) {
                            ui.statusText += " ${content.warnings.take(3).joinToString("；")}" +
                                if (content.warnings.size > 3) "；另有 ${content.warnings.size - 3} 条图片提示" else ""
                        }
                        ui.isStatusWarn = content.warnings.isNotEmpty()
                    }
                }
                is QuestionImportAssetExtractor.DecodeResult.Failure -> {
                    ui.statusText = decodeResult.userMessage
                    ui.isStatusWarn = true
                }
            }
        }
    }

    val answerFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || ui.isImportBusy) return@rememberLauncherForActivityResult
        ui.selectedAnswerFileName = queryFileName(context, uri)
        val fileSizeCheck = checkImportFileSize(context, uri, ui.selectedAnswerFileName)
        if (fileSizeCheck.blockMessage != null) {
            ui.statusText = fileSizeCheck.blockMessage
            ui.isStatusWarn = true
            return@rememberLauncherForActivityResult
        }
        ui.isImportBusy = true
        ui.busyText = "正在读取答案文件……"
        ui.statusText = fileSizeCheck.warnMessage ?: "正在读取答案文件：${ui.selectedAnswerFileName}"
        ui.isStatusWarn = fileSizeCheck.warnMessage != null
        importScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    readImportedText(context, uri, ui.selectedAnswerFileName)
                }
            }
            ui.isImportBusy = false
            when (val decodeResult = result.getOrElse {
                TextImportDecoder.DecodeResult.Failure("答案文件无法读取，可能已损坏或没有访问权限。")
            }) {
                is TextImportDecoder.DecodeResult.Success -> {
                    val text = decodeResult.text
                    if (text.isBlank()) {
                        ui.statusText = "已读取答案文件，但没有发现可用文本内容。请确认文件不是空白、扫描图片或旧版 xls。"
                        ui.isStatusWarn = true
                    } else {
                        ui.answerText = text
                        ui.answerTextEditorExpanded = text.length <= LARGE_TEXT_PREVIEW_THRESHOLD
                        clearParsedResult()
                        ui.statusText = "已读取答案文件：${ui.selectedAnswerFileName}。"
                        ui.isStatusWarn = false
                    }
                }
                is TextImportDecoder.DecodeResult.Failure -> {
                    ui.statusText = decodeResult.userMessage
                    ui.isStatusWarn = true
                }
            }
        }
    }

    // ---------------- Anki .apkg 导入（Round 12）
    // 与在线文档识别互补：Anki 卡组自带字段结构与媒体，走独立解析器，不经过文本解析流程。
    var ankiPreview by remember { mutableStateOf<AnkiDeckPreview?>(null) }
    var ankiPickedFile by remember { mutableStateOf<File?>(null) }
    val ankiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val displayName = queryFileName(context, uri)
        ui.isImportBusy = true
        ui.busyText = "正在解析 Anki 卡组……"
        ui.statusText = "正在解析 Anki 卡组：$displayName"
        ui.isStatusWarn = false
        importScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val target = File(context.cacheDir, "anki_import").apply { mkdirs() }.resolve("picked.apkg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: throw IllegalStateException("无法读取该文件")
                    val mediaDir = File(context.filesDir, "anki_media").apply { mkdirs() }
                    target to AnkiImporter.preview(context, target, mediaDir)
                }
            }
            ui.isImportBusy = false
            outcome.onSuccess { (file, preview) ->
                ui.ankiPickedFile = file
                ui.ankiPreview = preview
                ui.statusText = buildString {
                    append("Anki 卡组「${preview.deckName}」：${preview.questionCount} 题")
                    if (preview.mediaCount > 0) append("、${preview.mediaCount} 个媒体文件")
                    if (preview.skippedNotes > 0) append("，${preview.skippedNotes} 条笔记因空字段被跳过")
                }
                ui.isStatusWarn = preview.skippedNotes > 0
            }
            outcome.onFailure {
                ui.statusText = "Anki 卡组解析失败：${it.message ?: "文件可能已损坏"}"
                ui.isStatusWarn = true
            }
        }
    }

    actions.pickBankFile = { filePicker.launch(arrayOf("*/*")) }
    actions.pickAnswerFile = { answerFilePicker.launch(arrayOf("*/*")) }
    actions.pickAnki = { ankiPicker.launch(arrayOf("*/*")) }

    fun startParse() {
        if (ui.isImportBusy) return
        if (ui.rawText.isBlank() || (ui.useDualImport && ui.answerText.isBlank())) {
            ui.statusText = if (ui.useDualImport) {
                "请同时提供题目文本和答案文本，再开始双文件解析。"
            } else {
                "请先提供题库文本，再开始原生解析。"
            }
            ui.isStatusWarn = true
            return
        }

        val rawSnapshot = ui.rawText
        val answerSnapshot = ui.answerText
        val imagesSnapshot = ui.importedImages
        val dualSnapshot = ui.useDualImport
        ui.isImportBusy = true
        ui.busyText = if (dualSnapshot) "正在合并题目和答案……" else "正在解析题库文本……"
        ui.statusText = ui.busyText
        ui.isStatusWarn = false
        clearParsedResult()
        importScope.launch {
            val result = runCatching {
                withContext(Dispatchers.Default) {
                    val jsonPreview = if (!dualSnapshot) QuizRepository.parseImportJsonPreview(rawSnapshot) else null
                    if (jsonPreview != null && jsonPreview.banks.size > 1) {
                        throw IllegalArgumentException("${jsonPreview.message} 请在 我的 → 数据管理 → 导入题库 中导入多题库 JSON / 备份包。")
                    }
                    val jsonBank = jsonPreview?.banks?.singleOrNull()
                    val parsedResult = if (jsonBank != null) {
                        ImportResult(
                            questions = jsonBank.questions,
                            strategyName = "JSON题库导入",
                            warnings = emptyList(),
                            diagnostics = ImportDiagnostics(
                                normalizedLength = rawSnapshot.length,
                                blockCount = jsonBank.questions.size,
                                answeredCount = jsonBank.questions.count { it.answer.isNotEmpty() },
                                candidateCount = 1,
                                notes = listOf(jsonPreview.message)
                            )
                        )
                    } else if (dualSnapshot) {
                        QuizImportParser.parseDualText(rawSnapshot, answerSnapshot)
                    } else {
                        QuizImportParser.parseStandardText(rawSnapshot)
                    }
                    val finalResult = if (jsonBank == null && imagesSnapshot.isNotEmpty()) {
                        QuestionImageBinder.attach(parsedResult, imagesSnapshot)
                    } else {
                        parsedResult
                    }
                    finalResult to jsonPreview
                }
            }
            ui.isImportBusy = false
            result.onSuccess { (finalResult, jsonPreview) ->
                val jsonBank = jsonPreview?.banks?.singleOrNull()
                if (jsonBank != null) {
                    ui.newBankName = jsonBank.name.ifBlank { defaultImportBankName(ui.selectedFileName) }
            ui.newBankGroupName = jsonBank.groupName.trim().ifBlank { DEFAULT_BANK_GROUP_NAME }
                    ui.importedChapters = jsonBank.chapters
                }
                applyParsedResult(finalResult)
                if (jsonPreview != null && jsonBank != null) {
                    ui.statusText = jsonPreview.message
                    ui.isStatusWarn = false
                }
            }.onFailure { error ->
                ui.statusText = "解析失败：${error.message ?: "请检查题库文件格式"}"
                ui.isStatusWarn = true
            }
        }
    }

    fun deleteReviewQuestionAt(index: Int) {
        val deletedQuestionId = ui.editableQuestions.getOrNull(index)?.id
        val nextQuestions = ui.editableQuestions.filterIndexed { currentIndex, _ -> currentIndex != index }
        val baseWarnings = ui.importResult?.warnings.orEmpty().filterNot { warning ->
            deletedQuestionId != null && (importWarningQuestionId(warning) ?: aiWarningQuestionId(warning)) == deletedQuestionId
        }
        syncEditableQuestions(nextQuestions, baseWarnings)
        if (deletedQuestionId != null) {
            ui.aiReviewSuggestions = ui.aiReviewSuggestions.filterNot { it.questionId == deletedQuestionId }
            ui.aiReviewedQuestionIds = ui.aiReviewedQuestionIds.filterNot { it == deletedQuestionId }
            ui.aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds.filterNot { it == deletedQuestionId }
            ui.aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds.filterNot { it == deletedQuestionId }
        }
        ui.reviewEditingIndex = null
        ui.reviewEditFromFilterList = false
        ui.reviewIndex = index.coerceAtMost((nextQuestions.size - 1).coerceAtLeast(0))
        firstMatchingQuestionIndex(
            questions = nextQuestions,
            warnings = ui.importResult?.warnings.orEmpty(),
            aiSuggestions = ui.aiReviewSuggestions,
            aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
            aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
            aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds,
            filter = reviewFilterFromName(ui.reviewFilterName)
        )?.let { ui.reviewIndex = it }
        ui.statusText = "已从核对列表中移除 1 题。保存题库时会使用当前核对后的题目。"
        ui.isStatusWarn = false
    }

    actions.clearParsedResult = { clearImages -> clearParsedResult(clearImages) }
    actions.applyParsedResult = { applyParsedResult(it) }
    actions.syncEditableQuestions = { questions -> syncEditableQuestions(questions) }
    actions.syncEditableQuestionsWithWarnings = { questions, warnings ->
        syncEditableQuestions(questions, warnings)
    }
    actions.openAiTaskSheet = { openAiTaskSheet(it) }
    actions.launchAiBatch = { mode, targetQuestions, scopeLabel, previousState ->
        launchAiBatch(mode, targetQuestions, scopeLabel, previousState)
    }
    actions.continueAiBatch = { continueAiBatch(it) }
    actions.startParse = { startParse() }
    actions.deleteReviewQuestionAt = { deleteReviewQuestionAt(it) }

    if (ReviewEditOverlay(ui, actions)) return
    if (ReviewListOverlay(ui, actions)) return

    val importScrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { ui.importViewportHeightPx = it.height }
            .verticalScroll(importScrollState)
            .padding(
                start = ShirohaSpacing.Xl,
                top = ShirohaSpacing.Sm,
                end = ShirohaSpacing.Xl,
                bottom = ShirohaSpacing.Xxl
            ),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
    ) {
        ImportHeader(ui, actions)
        if (ui.isImportBusy) {
            ImportBusySection(ui)
        } else {
            ImportTextSection(ui, actions)
            if (ui.importResult != null) {
                ImportReviewSummary(ui)
                ReviewPanel(ui, actions)
                ImportActionsSection(ui, actions)
                ImportPreviewSection(ui)
            }
            if (ui.importResult == null && ui.rawText.isNotBlank()) {
                LoadingIllustration(
                    text = "准备好以后，点击“开始解析”。",
                    imageRes = R.drawable.illus_loading_state_webp
                )
            }
        }
    }

    AnkiPreviewDialog(ui, actions)
    AiTaskSheetDialogHost(ui, actions)
    AiCustomTotalDialogHost(ui, actions)
    AiCustomRangeDialogHost(ui)
    AiConfigPromptDialogHost(ui, actions)
}


internal const val LARGE_TEXT_PREVIEW_THRESHOLD = 5000
internal const val AI_WARNING_ID_MARKER = "__AI_QID__="
internal const val IMPORT_WARNING_ID_MARKER = "__IMPORT_QID__="
internal const val LARGE_TEXT_PREVIEW_CHARS = 1200
private const val IMPORT_FILE_WARN_BYTES = 30L * 1024L * 1024L
private const val IMPORT_FILE_BLOCK_BYTES = 80L * 1024L * 1024L
internal const val AI_CUSTOM_TOTAL_CHOICE = -1

internal enum class AiImportTaskMode(val displayName: String) {
    REVIEW("AI 核对"),
    ANALYSIS("AI 补解析")
}

internal enum class AiImportScope {
    CURRENT_FILTER,
    CURRENT_QUESTION,
    ANOMALY,
    ALL,
    CUSTOM_RANGE
}

internal enum class AiImportBatchStatus {
    RUNNING,
    STOPPING,
    STOPPED,
    COMPLETED,
    FAILED
}

internal data class AiImportBatchState(
    val mode: AiImportTaskMode,
    val scopeLabel: String,
    val status: AiImportBatchStatus,
    val total: Int,
    val completed: Int,
    val generated: Int,
    val missing: Int,
    val currentBatch: Int,
    val totalBatches: Int,
    val failedBatches: Int,
    val elapsedSeconds: Int,
    val pendingQuestionIds: List<String>,
    val message: String
)

internal sealed interface AiImportBatchResponse {
    data class Review(val suggestions: List<AiReviewSuggestion>) : AiImportBatchResponse
    data class Analysis(val suggestions: List<AiAnalysisSuggestion>) : AiImportBatchResponse
}

internal fun aiImportBatchSize(mode: AiImportTaskMode): Int {
    val configuredSize = QuizRepository.aiMaxQuestions.coerceIn(5, 100)
    return when (mode) {
        AiImportTaskMode.REVIEW -> configuredSize
        AiImportTaskMode.ANALYSIS -> configuredSize.coerceAtMost(10)
    }
}

internal fun aiImportScopeQuestions(
    mode: AiImportTaskMode,
    scope: AiImportScope,
    questions: List<Question>,
    warnings: List<ImportWarning>,
    currentFilter: ReviewFilter,
    currentIndex: Int,
    customStart: Int,
    customEnd: Int,
    aiSuggestions: List<AiReviewSuggestion>,
    aiReviewedQuestionIds: List<String>,
    aiAnalyzedQuestionIds: List<String>,
    aiAnalysisAppliedQuestionIds: List<String>
): List<Question> {
    val scopedQuestions = when (scope) {
        AiImportScope.CURRENT_FILTER -> questions.filter { question: Question ->
            questionMatchesFilter(
                question = question,
                warnings = warningsForQuestion(question, warnings),
                filter = currentFilter,
                aiSuggestions = aiSuggestionsForQuestion(question, aiSuggestions),
                aiReviewedQuestionIds = aiReviewedQuestionIds,
                aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
                aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds
            )
        }
        AiImportScope.CURRENT_QUESTION -> questions.getOrNull(currentIndex)?.let { listOf(it) }.orEmpty()
        AiImportScope.ANOMALY -> questions.filter { question: Question ->
            hasReviewAnomaly(question, warningsForQuestion(question, warnings))
        }
        AiImportScope.ALL -> questions
        AiImportScope.CUSTOM_RANGE -> {
            if (questions.isEmpty() || customStart < 1 || customEnd < customStart) {
                emptyList()
            } else {
                val startIndex = (customStart - 1).coerceIn(0, questions.lastIndex)
                val endExclusive = customEnd.coerceIn(startIndex + 1, questions.size)
                questions.subList(startIndex, endExclusive)
            }
        }
    }
    return when (mode) {
        AiImportTaskMode.REVIEW -> scopedQuestions
        AiImportTaskMode.ANALYSIS -> scopedQuestions.filter(::shouldApplyAiAnalysis)
    }
}

internal fun aiImportScopeLabel(
    mode: AiImportTaskMode,
    scope: AiImportScope,
    currentFilterLabel: String,
    customStart: Int,
    customEnd: Int
): String {
    return when (mode) {
        AiImportTaskMode.REVIEW -> when (scope) {
            AiImportScope.CURRENT_FILTER -> "当前筛选：$currentFilterLabel"
            AiImportScope.CURRENT_QUESTION -> "当前题"
            AiImportScope.ANOMALY -> "仅异常题"
            AiImportScope.ALL -> "全部题目"
            AiImportScope.CUSTOM_RANGE -> "第${customStart}～${customEnd}题"
        }
        AiImportTaskMode.ANALYSIS -> when (scope) {
            AiImportScope.CURRENT_FILTER -> "当前筛选中的缺/短解析题"
            AiImportScope.CURRENT_QUESTION -> "当前题"
            AiImportScope.ANOMALY -> "异常题中的缺/短解析题"
            AiImportScope.ALL -> "全部缺/短解析题"
            AiImportScope.CUSTOM_RANGE -> "第${customStart}～${customEnd}题中的缺/短解析题"
        }
    }
}

private fun aiImportScopeOptionLabel(
    mode: AiImportTaskMode,
    scope: AiImportScope
): String = when (mode) {
    AiImportTaskMode.REVIEW -> when (scope) {
        AiImportScope.CURRENT_FILTER -> "当前筛选结果"
        AiImportScope.CURRENT_QUESTION -> "当前题"
        AiImportScope.ANOMALY -> "仅异常题"
        AiImportScope.ALL -> "全部题目"
        AiImportScope.CUSTOM_RANGE -> "自定义范围"
    }
    AiImportTaskMode.ANALYSIS -> when (scope) {
        AiImportScope.CURRENT_FILTER -> "当前筛选中的缺/短解析题"
        AiImportScope.CURRENT_QUESTION -> "当前题"
        AiImportScope.ANOMALY -> "异常题中的缺/短解析题"
        AiImportScope.ALL -> "全部缺/短解析题"
        AiImportScope.CUSTOM_RANGE -> "自定义范围内缺/短解析题"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiImportRangeSheet(
    mode: AiImportTaskMode,
    selectedScope: AiImportScope,
    scopeCounts: Map<AiImportScope, Int>,
    currentFilterLabel: String,
    customRangeStart: Int,
    customRangeEnd: Int,
    skipProcessed: Boolean,
    totalChoice: Int,
    customTotal: Int,
    eligibleCount: Int,
    plannedCount: Int,
    estimatedBatches: Int,
    batchSize: Int,
    onScopeChange: (AiImportScope) -> Unit,
    onSkipProcessedChange: (Boolean) -> Unit,
    onTotalChoiceChange: (Int) -> Unit,
    onDismiss: () -> Unit,
    onStart: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = ShirohaSpacing.Xl)
                .padding(bottom = ShirohaSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            Text(
                text = mode.displayName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "选择本次需要处理的题目",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = "处理范围",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            AiImportScope.values().forEach { scope ->
                val subtitle = when (scope) {
                    AiImportScope.CURRENT_FILTER -> "当前筛选：$currentFilterLabel"
                    AiImportScope.CUSTOM_RANGE -> "按导入列表顺序：第${customRangeStart}～${customRangeEnd}题"
                    else -> null
                }
                AiImportScopeOptionRow(
                    label = aiImportScopeOptionLabel(
                        mode = mode,
                        scope = scope
                    ),
                    subtitle = subtitle,
                    count = scopeCounts[scope] ?: 0,
                    selected = selectedScope == scope,
                    onClick = { onScopeChange(scope) }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (mode == AiImportTaskMode.REVIEW) "跳过已经核对的题目" else "跳过已经尝试过的题目",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (mode == AiImportTaskMode.REVIEW) {
                            "关闭后可重新核对当前范围。"
                        } else {
                            "关闭后可重试仍缺少解析的题目。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = skipProcessed,
                    onCheckedChange = onSkipProcessedChange
                )
            }

            Text(
                text = "本次最多处理",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(10, 20, 50, AI_CUSTOM_TOTAL_CHOICE).forEach { choice ->
                    val label = when {
                        choice == AI_CUSTOM_TOTAL_CHOICE && totalChoice == AI_CUSTOM_TOTAL_CHOICE -> "${customTotal}题"
                        choice == AI_CUSTOM_TOTAL_CHOICE -> "自定义"
                        else -> choice.toString()
                    }
                    AiImportTotalChoice(
                        label = label,
                        selected = totalChoice == choice,
                        modifier = Modifier.weight(1f),
                        onClick = { onTotalChoiceChange(choice) }
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ShirohaRadius.Md),
                color = ShirohaColors.CardMuted,
                border = BorderStroke(ShirohaDimens.Hairline, ShirohaColors.LineSoft)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "当前可处理：$eligibleCount 题",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "预计本次处理：$plannedCount 题${if (plannedCount > 0) " · $estimatedBatches 批" else ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "每批最多 $batchSize 题，由软件自动分批。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (mode == AiImportTaskMode.ANALYSIS) {
                        Text(
                            text = "只处理缺少或过短的解析，不覆盖已有完整解析。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    modifier = Modifier.weight(0.35f),
                    onClick = onDismiss
                ) {
                    Text("取消")
                }
                ActionPillButton(
                    icon = Icons.Rounded.PlayArrow,
                    text = if (mode == AiImportTaskMode.REVIEW) "开始核对" else "开始补解析",
                    primary = true,
                    modifier = Modifier
                        .weight(0.65f)
                        .height(ShirohaDimens.ActionButtonMinHeight),
                    fillWidthContent = true,
                    enabled = plannedCount > 0,
                    onClick = onStart
                )
            }
        }
    }
}

@Composable
private fun AiImportScopeOptionRow(
    label: String,
    subtitle: String?,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 50.dp)
            .shirohaNoRippleClickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = "$count 题",
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AiImportTotalChoice(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .shirohaNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(ShirohaRadius.Pill),
        color = if (selected) ShirohaColors.BrandPrimarySoft else ShirohaColors.CardWhite86,
        border = BorderStroke(
            ShirohaDimens.Hairline,
            if (selected) ShirohaColors.LineSelected else ShirohaColors.LineSoft
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
internal fun AiImportBatchProgressCard(
    state: AiImportBatchState,
    onStop: () -> Unit,
    onContinue: () -> Unit
) {
    val progress = if (state.total <= 0) 0f else state.completed.toFloat() / state.total.toFloat()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ShirohaRadius.Lg),
        color = ShirohaColors.CardMuted,
        border = BorderStroke(ShirohaDimens.Hairline, ShirohaColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (state.status) {
                        AiImportBatchStatus.RUNNING -> "${state.mode.displayName}中"
                        AiImportBatchStatus.STOPPING -> "正在停止${state.mode.displayName}"
                        AiImportBatchStatus.STOPPED -> "${state.mode.displayName}已停止"
                        AiImportBatchStatus.COMPLETED -> "${state.mode.displayName}完成"
                        AiImportBatchStatus.FAILED -> "${state.mode.displayName}失败"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${state.completed}/${state.total}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = state.scopeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LinearProgressIndicator(
                progress = progress.coerceIn(0f, 1f),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "当前批次 ${state.currentBatch}/${state.totalBatches} · 已用时 ${formatElapsedSeconds(state.elapsedSeconds)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = when (state.mode) {
                    AiImportTaskMode.REVIEW -> "生成建议 ${state.generated} 条${if (state.failedBatches > 0) " · 失败批次 ${state.failedBatches}" else ""}"
                    AiImportTaskMode.ANALYSIS -> "成功写入 ${state.generated} 题 · 未写入 ${state.missing} 题${if (state.failedBatches > 0) " · 失败批次 ${state.failedBatches}" else ""}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodySmall,
                color = if (state.status == AiImportBatchStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            when (state.status) {
                AiImportBatchStatus.RUNNING -> {
                    TextButton(onClick = onStop) {
                        Text("停止处理")
                    }
                }
                AiImportBatchStatus.STOPPING -> {
                    Text(
                        text = "当前请求完成后停止，已完成结果不会丢失。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                AiImportBatchStatus.STOPPED,
                AiImportBatchStatus.FAILED -> {
                    if (state.pendingQuestionIds.isNotEmpty()) {
                        ActionPillButton(
                            icon = Icons.Rounded.Refresh,
                            text = "继续处理",
                            primary = true,
                            onClick = onContinue
                        )
                    }
                }
                AiImportBatchStatus.COMPLETED -> {
                    ActionPillButton(
                        icon = Icons.Rounded.Refresh,
                        text = "继续处理",
                        primary = false,
                        onClick = onContinue
                    )
                }
            }
        }
    }
}

@Composable
internal fun AiNumberInputDialog(
    title: String,
    message: String,
    value: String,
    label: String,
    error: String?,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    isError = error != null
                )
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
internal fun AiRangeInputDialog(
    startValue: String,
    endValue: String,
    maxQuestionCount: Int,
    error: String?,
    onStartValueChange: (String) -> Unit,
    onEndValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义题目范围") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "按当前导入列表顺序计算，共 $maxQuestionCount 题。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = startValue,
                        onValueChange = onStartValueChange,
                        label = { Text("起始题") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        isError = error != null
                    )
                    OutlinedTextField(
                        value = endValue,
                        onValueChange = onEndValueChange,
                        label = { Text("结束题") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        isError = error != null
                    )
                }
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

internal fun formatElapsedSeconds(totalSeconds: Int): String {
    val safeSeconds = totalSeconds.coerceAtLeast(0)
    val minutes = safeSeconds / 60
    val seconds = safeSeconds % 60
    return if (minutes > 0) "${minutes}分${seconds}秒" else "${seconds}秒"
}

@Composable
internal fun LargeImportTextPreview(
    text: String,
    label: String,
    showEditButton: Boolean = true,
    onEditFullText: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ShirohaRadius.Lg),
        color = ShirohaColors.CardWhite78,
        border = BorderStroke(ShirohaDimens.Hairline, ShirohaColors.LineSoft)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (showEditButton) {
                    Spacer(Modifier.width(10.dp))
                    ActionPillButton(
                        icon = Icons.Rounded.Edit,
                        text = "编辑全文",
                        primary = false,
                        onClick = onEditFullText
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SelectionContainer {
                Text(
                    text = text.take(LARGE_TEXT_PREVIEW_CHARS).trimEnd() + if (text.length > LARGE_TEXT_PREVIEW_CHARS) "\n……" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FullImportTextEditorScreen(
    title: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    onBack: () -> Unit
) {
    var showFindReplaceDialog by rememberSaveable { mutableStateOf(false) }
    var findText by rememberSaveable { mutableStateOf("") }
    var replaceText by rememberSaveable { mutableStateOf("") }
    var useRegexFind by rememberSaveable { mutableStateOf(false) }
    var findReplaceError by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Sm)) {
            Text(
                text = "Edit",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(12.dp))
                EditorSaveButton(onClick = onBack)
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(ShirohaRadius.Lg),
            color = ShirohaColors.CardSoft,
            border = BorderStroke(ShirohaDimens.Hairline, ShirohaColors.LineSoft)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(ShirohaSpacing.Xl)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "全文编辑",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    ActionPillButton(
                        icon = Icons.Rounded.Search,
                        text = "查找",
                        primary = false,
                        onClick = { showFindReplaceDialog = true }
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    minLines = 16,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    placeholder = { Text(placeholder) }
                )
            }
        }
    }

    if (showFindReplaceDialog) {
        AlertDialog(
            onDismissRequest = { showFindReplaceDialog = false },
            title = { Text("查找 / 替换") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = findText,
                        onValueChange = { findText = it },
                        label = { Text("查找内容") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = { replaceText = it },
                        label = { Text("替换内容（留空则删除）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (useRegexFind) "正则模式已开启" else "普通文本匹配",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            useRegexFind = !useRegexFind
                            findReplaceError = null
                        }) {
                            Text(if (useRegexFind) "关闭正则" else "使用正则")
                        }
                    }
                    Text(
                        text = if (useRegexFind) {
                            "会按正则表达式替换全部匹配内容；替换内容不填时，将直接删除匹配文本。"
                        } else {
                            "会替换全部匹配内容；替换内容不填时，将直接删除匹配文本。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    findReplaceError?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = findText.isNotBlank(),
                    onClick = {
                        val updatedText = if (useRegexFind) {
                            runCatching { Regex(findText).replace(value, replaceText) }
                                .onFailure { error ->
                                    findReplaceError = "正则表达式无效：${error.message ?: "请检查语法"}"
                                }
                                .getOrNull()
                        } else {
                            value.replace(findText, replaceText)
                        }
                        if (updatedText != null) {
                            onValueChange(updatedText)
                            findReplaceError = null
                            showFindReplaceDialog = false
                        }
                    }
                ) {
                    Text(if (replaceText.isBlank()) "删除" else "全部替换")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFindReplaceDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun EditorSaveButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(ShirohaRadius.Pill)
    Surface(
        modifier = Modifier
            .height(38.dp)
            .shirohaNoRippleClickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.primary,
        border = BorderStroke(ShirohaDimens.Hairline, MaterialTheme.colorScheme.primary)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Save,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = ShirohaColors.TextOnBrand
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "保存更改",
                color = ShirohaColors.TextOnBrand,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 无边框输入框配色：透明指示线 + 轻底色，避免与页面背景形成"框套框"。 */
@Composable
internal fun flatEditorColors() = TextFieldDefaults.colors(
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
)

@Composable
private fun ImportModeChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ActionPillButton(
        icon = icon,
        text = text,
        primary = selected,
        modifier = modifier,
        fillWidthContent = true,
        onClick = onClick
    )
}


@Composable
private fun ReviewTypeChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .shirohaNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(ShirohaRadius.Pill),
        color = if (selected) ShirohaColors.BrandPrimarySoft else ShirohaColors.CardMuted,
        border = BorderStroke(
            1.dp,
            if (selected) ShirohaColors.LineSelected else ShirohaColors.LineSoft
        )
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) MaterialTheme.colorScheme.primary else ShirohaColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


@Composable
private fun ReviewCompactButton(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 38.dp)
            .shirohaNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(ShirohaRadius.Pill),
        color = if (primary) MaterialTheme.colorScheme.primary else ShirohaColors.CardWhite86,
        border = BorderStroke(ShirohaDimens.Hairline, if (primary) MaterialTheme.colorScheme.primary else ShirohaColors.LineStrong)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = if (primary) ShirohaColors.TextOnBrand else MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = text,
                color = if (primary) ShirohaColors.TextOnBrand else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NativeImportSummary(
    result: ImportResult,
    aiSuggestions: List<AiReviewSuggestion>,
    aiReviewedQuestionIds: List<String>,
    aiAnalyzedQuestionIds: List<String>,
    aiAnalysisAppliedQuestionIds: List<String>
) {
    val hardCount = result.warnings.count { it.level == WarningLevel.ERROR }
    val softCount = result.warnings.count { it.level == WarningLevel.WARNING }
    val answeredCount = result.questions.count { it.answer.isNotEmpty() }
    val imageQuestionCount = result.questions.count { it.images.isNotEmpty() }
    val missingAnalysisCount = result.questions.count(::shouldApplyAiAnalysis)
    val aiReviewedIdSet = aiReviewedQuestionIds.toSet()
    val aiAnalyzedIdSet = aiAnalyzedQuestionIds.toSet()
    val aiAnalysisAppliedIdSet = aiAnalysisAppliedQuestionIds.toSet()
    val aiReviewSuggestionCount = result.questions.count { question ->
        aiSuggestionsForQuestion(question, aiSuggestions).any(::isActionableAiSuggestion)
    }
    val aiApplicableCount = result.questions.count { question ->
        aiSuggestionsForQuestion(question, aiSuggestions).any(::canApplyAiSuggestion)
    }
    val aiNeedConfirmCount = result.questions.count { question ->
        aiSuggestionsForQuestion(question, aiSuggestions).any(::isNeedHumanReviewAiSuggestion)
    }
    val aiHardErrorCount = result.questions.count { question ->
        aiSuggestionsForQuestion(question, aiSuggestions).any(::isHardErrorAiSuggestion)
    }
    val aiReviewedCount = result.questions.count { it.id in aiReviewedIdSet }
    val aiAnalyzedCount = result.questions.count { it.id in aiAnalyzedIdSet }
    val aiAnalysisAppliedCount = result.questions.count { it.id in aiAnalysisAppliedIdSet }

    GlassCard {
        Text(
            text = "解析结果",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatusChip("策略：${result.strategyName}", selected = true)
            StatusChip("识别题数：${result.questions.size}", selected = true)
            StatusChip("已识别答案：$answeredCount", selected = answeredCount == result.questions.size)
            if (imageQuestionCount > 0) StatusChip("图片题：$imageQuestionCount", selected = true)
            StatusChip("硬错误：$hardCount", selected = hardCount == 0)
            StatusChip("提示：$softCount", selected = softCount == 0)
            StatusChip("缺/短解析：$missingAnalysisCount", selected = missingAnalysisCount == 0)
            if (aiReviewedCount > 0) StatusChip("AI已核对：$aiReviewedCount", selected = true)
            if (aiReviewSuggestionCount > 0) StatusChip("AI建议：$aiReviewSuggestionCount", selected = true)
            if (aiApplicableCount > 0) StatusChip("可采纳：$aiApplicableCount", selected = true)
            if (aiNeedConfirmCount > 0) StatusChip("需确认：$aiNeedConfirmCount", selected = false)
            if (aiHardErrorCount > 0) StatusChip("AI硬错误：$aiHardErrorCount", selected = false)
            if (aiAnalyzedCount > 0) StatusChip("AI已尝试解析：$aiAnalyzedCount", selected = true)
            if (aiAnalysisAppliedCount > 0) StatusChip("AI已补解析：$aiAnalysisAppliedCount", selected = true)
        }
        if (result.warnings.isNotEmpty()) {
            val (globalWarnings, questionWarnings) = result.warnings.partition { warning ->
                result.questions.none { question -> warningBelongsToQuestion(warning, question) }
            }
            if (globalWarnings.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "全局提示",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                globalWarnings.forEach { warning ->
                    NoticeCard(
                        text = importWarningSummaryText(warning, result.questions),
                        warning = warning.level != WarningLevel.NORMAL
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (questionWarnings.isNotEmpty()) {
                Spacer(Modifier.height(if (globalWarnings.isEmpty()) 14.dp else 6.dp))
                Text(
                    text = "题目提示",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                questionWarnings.take(6).forEach { warning ->
                    NoticeCard(
                        text = importWarningSummaryText(warning, result.questions),
                        warning = warning.level != WarningLevel.NORMAL
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (questionWarnings.size > 6) {
                    Text(
                        text = "另有 ${questionWarnings.size - 6} 条题目提示，请在沉浸核对中查看对应题目。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (result.diagnostics.notes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "候选策略诊断",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
            result.diagnostics.notes.take(4).forEach { note ->
                Text(
                    text = "• $note",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
internal fun NativeImportPreview(
    questions: List<Question>,
    totalQuestionCount: Int,
    onlyShowAnomaly: Boolean,
    aiSuggestions: List<AiReviewSuggestion>,
    aiReviewedQuestionIds: List<String>,
    aiAnalyzedQuestionIds: List<String>,
    aiAnalysisAppliedQuestionIds: List<String>
) {
    GlassCard {
        Text(
            text = if (onlyShowAnomaly) "异常题预览" else "快速预览",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(12.dp))
        if (questions.isEmpty()) {
            NoticeCard(
                text = if (onlyShowAnomaly) "当前没有可预览的异常题。" else "当前没有可预览的题目。",
                warning = false
            )
            return@GlassCard
        }
        questions.take(8).forEach { question ->
            val answerText = answerDisplayText(question)
            val optionText = question.options.joinToString("  ") { "${it.key}. ${it.text}" }
            val hasFormula = BuildConfig.MATH_RENDERING_ENABLED &&
                remember(question.question) { LatexSegmenter.containsMath(question.question) }

            Text(
                text = "${question.number}. ${typeLabel(question.type)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            SelectionContainer {
                MathText(
                    text = question.question,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (hasFormula) {
                val clipboard = LocalClipboardManager.current
                TextButton(onClick = { clipboard.setText(AnnotatedString(question.question)) }) {
                    Text("复制题干")
                }
            }
            if (question.images.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                QuestionImagesBlock(question.images, maxPreviewHeight = 220.dp, showMeta = true)
            }
            if (optionText.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                MathText(
                    text = optionText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            MathText(
                text = if (question.type == QuestionType.SHORT) {
                    "答案：\n$answerText"
                } else {
                    "答案：$answerText"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            val questionTags = importPreviewQuestionTags(
                question = question,
                aiSuggestions = aiSuggestionsForQuestion(question, aiSuggestions),
                aiReviewedQuestionIds = aiReviewedQuestionIds,
                aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
                aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds
            )
            if (questionTags.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = questionTags,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (question.analysis.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                MathText(
                    text = "解析：${question.analysis}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(18.dp))
        }
        if (questions.size > 8) {
            NoticeCard("当前仅展示前 8 题用于快速预览，完整核对请进入沉浸核对。", warning = false)
        } else if (onlyShowAnomaly && questions.size < totalQuestionCount) {
            NoticeCard("当前仅预览异常题。点击上方“显示全部题”可恢复全部预览。", warning = false)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun NativeQuestionReviewScreen(
    questions: List<Question>,
    warnings: List<ImportWarning>,
    aiSuggestions: List<AiReviewSuggestion>,
    aiReviewedQuestionIds: List<String>,
    aiAnalyzedQuestionIds: List<String>,
    aiAnalysisAppliedQuestionIds: List<String>,
    filter: ReviewFilter,
    currentIndex: Int,
    focusFilterListTick: Int,
    onFilterChange: (ReviewFilter) -> Unit,
    onIndexChange: (Int) -> Unit,
    onQuestionChange: (Int, Question) -> Unit,
    onApplyAiSuggestion: (Int, AiReviewSuggestion) -> Unit,
    onDeleteQuestion: (Int) -> Unit,
    onEditQuestion: (Int, Boolean) -> Unit,
    onBack: () -> Unit
) {
    if (questions.isEmpty()) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
            verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
        ) {
            ShirohaHeader(
                kicker = "Review",
                title = "沉浸核对",
                subtitle = "当前没有可核对的题目。"
            )
            ActionPillButton(
                icon = Icons.Rounded.ArrowBack,
                text = "返回导入页",
                primary = false,
                onClick = onBack
            )
        }
        return
    }

    val activeFilterCount = reviewFilterCount(
        questions = questions,
        warnings = warnings,
        aiSuggestions = aiSuggestions,
        aiReviewedQuestionIds = aiReviewedQuestionIds,
        aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
        aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds,
        filter = filter
    )
    val activeFilter = if (filter != ReviewFilter.ALL && activeFilterCount <= 0) ReviewFilter.ALL else filter
    val allIndices = questions.indices.toList()
    val filteredIndices = questions.indices.filter { index ->
        val candidate = questions[index]
        questionMatchesFilter(
            question = candidate,
            warnings = warningsForQuestion(candidate, warnings),
            filter = activeFilter,
            aiSuggestions = aiSuggestionsForQuestion(candidate, aiSuggestions),
            aiReviewedQuestionIds = aiReviewedQuestionIds,
            aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
            aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds
        )
    }
    val visibleIndices = if (activeFilter == ReviewFilter.ALL) allIndices else filteredIndices
    val safeIndex = when {
        questions.isEmpty() -> 0
        activeFilter == ReviewFilter.ALL -> currentIndex.coerceIn(0, questions.lastIndex)
        currentIndex in visibleIndices -> currentIndex
        visibleIndices.isNotEmpty() -> visibleIndices.first()
        else -> currentIndex.coerceIn(0, questions.lastIndex)
    }
    val question = questions[safeIndex]
    val questionWarnings = warningsForQuestion(question, warnings)
    val questionAiSuggestions = aiSuggestions.filter { it.questionId == question.id && isActionableAiSuggestion(it) }
    val visiblePosition = visibleIndices.indexOf(safeIndex).takeIf { it >= 0 } ?: 0
    val reviewScrollState = rememberScrollState()
    val filterListBringIntoViewRequester = remember { BringIntoViewRequester() }
    var filterListRootY by remember { mutableStateOf(0f) }
    val focusTopOffsetPx = with(LocalDensity.current) { 24.dp.toPx() }

    LaunchedEffect(focusFilterListTick, activeFilter, visibleIndices.size, safeIndex) {
        if (focusFilterListTick > 0 && activeFilter != ReviewFilter.ALL && visibleIndices.size > 1) {
            delay(120)
            val targetScroll = (reviewScrollState.value + filterListRootY - focusTopOffsetPx)
                .roundToInt()
                .coerceAtLeast(0)
            reviewScrollState.animateScrollTo(targetScroll)
            filterListBringIntoViewRequester.bringIntoView()
        }
    }

    Column(
        modifier = Modifier
            .verticalScroll(reviewScrollState)
            .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
    ) {
        ShirohaHeader(
            kicker = "Review",
            title = "沉浸核对",
            subtitle = "逐题核对导入结果，可先筛选异常或无答案。"
        )

        GlassCard {
            Text(
                text = "核对筛选",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReviewFilter.values().forEach { item ->
                    val count = reviewFilterCount(
                        questions = questions,
                        warnings = warnings,
                        aiSuggestions = aiSuggestions,
                        aiReviewedQuestionIds = aiReviewedQuestionIds,
                        aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
                        aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds,
                        filter = item
                    )
                    if (item == ReviewFilter.ALL || count > 0) {
                        ReviewTypeChip(
                            text = "${reviewFilterLabel(item)} $count",
                            selected = activeFilter == item,
                            onClick = { onFilterChange(item) }
                        )
                    }
                }
            }
            if (activeFilter != ReviewFilter.ALL && visibleIndices.isEmpty()) {
                Spacer(Modifier.height(12.dp))
                NoticeCard("当前筛选下没有需要核对的题目，可以切换到“全部”继续浏览。", warning = false)
            }
        }

        if (activeFilter != ReviewFilter.ALL && visibleIndices.isEmpty()) {
            ActionPillButton(
                icon = Icons.Rounded.ArrowBack,
                text = "返回导入页",
                primary = false,
                onClick = onBack
            )
            return@Column
        }

        GlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "第 ${safeIndex + 1} / ${questions.size} 题",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(typeLabel(question.type))
                            append(" · 答案：")
                            append(answerDisplayText(question))
                            if (activeFilter != ReviewFilter.ALL) {
                                append(" · ${reviewFilterLabel(activeFilter)} ${visiblePosition + 1}/${visibleIndices.size}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ReviewCompactButton(
                    icon = Icons.Rounded.CheckCircle,
                    text = "保存返回",
                    primary = true,
                    onClick = onBack
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReviewCompactButton(
                    icon = Icons.Rounded.Edit,
                    text = "编辑本题",
                    modifier = Modifier.weight(1f),
                    onClick = { onEditQuestion(safeIndex, false) }
                )
                ReviewCompactButton(
                    icon = Icons.Rounded.ArrowBack,
                    text = if (activeFilter == ReviewFilter.ALL) "上一题" else "上一条",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val target = previousIndexInList(visibleIndices, safeIndex) ?: (safeIndex - 1)
                        onIndexChange(target)
                    }
                )
                ReviewCompactButton(
                    icon = Icons.Rounded.ArrowForward,
                    text = if (activeFilter == ReviewFilter.ALL) "下一题" else "下一条",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val target = nextIndexInList(visibleIndices, safeIndex) ?: (safeIndex + 1)
                        onIndexChange(target)
                    }
                )
            }
        }

        ReviewQuestionAssistBlocks(
            question = question,
            questionWarnings = questionWarnings,
            questionAiSuggestions = questionAiSuggestions,
            aiReviewedQuestionIds = aiReviewedQuestionIds,
            aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
            aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds,
            onApplyAiSuggestion = { suggestion -> onApplyAiSuggestion(safeIndex, suggestion) }
        )

        if (activeFilter != ReviewFilter.ALL && visibleIndices.size > 1) {
            ReviewFilteredJumpList(
                questions = questions,
                indices = visibleIndices,
                currentIndex = safeIndex,
                warnings = warnings,
                onIndexChange = onIndexChange,
                onEditQuestion = { index -> onEditQuestion(index, true) },
                modifier = Modifier
                    .bringIntoViewRequester(filterListBringIntoViewRequester)
                    .onGloballyPositioned { coordinates ->
                        filterListRootY = coordinates.positionInRoot().y
                    }
            )
        }

        ReviewQuestionEditorContent(
            question = question,
            onQuestionChange = { updatedQuestion -> onQuestionChange(safeIndex, updatedQuestion) },
            onDeleteQuestion = { onDeleteQuestion(safeIndex) }
        )
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewQuestionEditScreen(
    question: Question,
    questionIndex: Int,
    totalCount: Int,
    questionWarnings: List<ImportWarning>,
    questionAiSuggestions: List<AiReviewSuggestion>,
    aiReviewedQuestionIds: List<String>,
    aiAnalyzedQuestionIds: List<String>,
    aiAnalysisAppliedQuestionIds: List<String>,
    onQuestionChange: (Question) -> Unit,
    onApplyAiSuggestion: (AiReviewSuggestion) -> Unit,
    onDeleteQuestion: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
    ) {
        ShirohaHeader(
            kicker = "Edit",
            title = "编辑题目",
            subtitle = "第 ${questionIndex + 1} / $totalCount 题 · ${typeLabel(question.type)} · 答案：${answerDisplayText(question)}"
        )

        GlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "题目编辑",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "修改内容会同步回沉浸核对列表。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ReviewCompactButton(
                    icon = Icons.Rounded.CheckCircle,
                    text = "保存更改",
                    primary = true,
                    onClick = onBack
                )
            }
        }

        ReviewQuestionAssistBlocks(
            question = question,
            questionWarnings = questionWarnings,
            questionAiSuggestions = questionAiSuggestions,
            aiReviewedQuestionIds = aiReviewedQuestionIds,
            aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
            aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds,
            onApplyAiSuggestion = onApplyAiSuggestion
        )

        ReviewQuestionEditorContent(
            question = question,
            onQuestionChange = onQuestionChange,
            onDeleteQuestion = onDeleteQuestion
        )
    }
}

@Composable
private fun ReviewQuestionAssistBlocks(
    question: Question,
    questionWarnings: List<ImportWarning>,
    questionAiSuggestions: List<AiReviewSuggestion>,
    aiReviewedQuestionIds: List<String>,
    aiAnalyzedQuestionIds: List<String>,
    aiAnalysisAppliedQuestionIds: List<String>,
    onApplyAiSuggestion: (AiReviewSuggestion) -> Unit
) {
    if (questionWarnings.isNotEmpty()) {
        GlassCard {
            Text(
                text = "本题提示",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            questionWarnings.forEach { warning ->
                NoticeCard(displayImportWarningMessage(warning.message), warning = warning.level != WarningLevel.NORMAL)
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (question.id in aiReviewedQuestionIds.toSet() && questionAiSuggestions.isEmpty()) {
        GlassCard {
            Text(
                text = "AI 核对状态",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            NoticeCard("AI 已核对本题：未发现需要显示的重点问题。", warning = false)
        }
    }

    if (shouldApplyAiAnalysis(question) || question.id in aiAnalyzedQuestionIds.toSet() || question.id in aiAnalysisAppliedQuestionIds.toSet()) {
        GlassCard {
            Text(
                text = "AI 补解析状态",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            NoticeCard(
                text = analysisStatusText(
                    question = question,
                    aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
                    aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds
                ),
                warning = shouldApplyAiAnalysis(question) && question.id !in aiAnalysisAppliedQuestionIds.toSet()
            )
        }
    }

    if (questionAiSuggestions.isNotEmpty()) {
        GlassCard {
            Text(
                text = "AI 核对建议",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            questionAiSuggestions.forEach { suggestion ->
                AiReviewSuggestionCard(
                    suggestion = suggestion,
                    onApply = { onApplyAiSuggestion(suggestion) }
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewQuestionEditorContent(
    question: Question,
    onQuestionChange: (Question) -> Unit,
    onDeleteQuestion: (() -> Unit)? = null
) {
    var showRemoveImagesConfirm by remember(question.id) { mutableStateOf(false) }
    var showDeleteLastOptionConfirm by remember(question.id) { mutableStateOf(false) }
    var showDeleteQuestionConfirm by remember(question.id) { mutableStateOf(false) }

    if (showRemoveImagesConfirm) {
        ShirohaDangerConfirmDialog(
            title = "确认移除本题图片？",
            message = "这会从当前核对题目中移除已绑定图片。保存题库时会使用移除图片后的题目。",
            confirmText = "确认移除",
            onDismiss = { showRemoveImagesConfirm = false },
            onConfirm = {
                onQuestionChange(question.copy(images = emptyList()))
                showRemoveImagesConfirm = false
            }
        )
    }

    if (showDeleteLastOptionConfirm) {
        ShirohaDangerConfirmDialog(
            title = "确认删除最后一个选项？",
            message = "这会删除当前题目的最后一个选项。保存题库时会使用删除后的题目。",
            confirmText = "确认删除",
            onDismiss = { showDeleteLastOptionConfirm = false },
            onConfirm = {
                if (question.options.isNotEmpty()) {
                    onQuestionChange(question.copy(options = question.options.dropLast(1)))
                }
                showDeleteLastOptionConfirm = false
            }
        )
    }

    if (showDeleteQuestionConfirm) {
        ShirohaDangerConfirmDialog(
            title = "确认删除本题？",
            message = "这会从当前核对列表中删除本题。保存题库时会使用删除后的题目列表。",
            confirmText = "确认删除",
            onDismiss = { showDeleteQuestionConfirm = false },
            onConfirm = {
                onDeleteQuestion?.invoke()
                showDeleteQuestionConfirm = false
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)) {
        GlassCard {
            Text(
                text = "题目内容",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = question.number,
                    onValueChange = { value ->
                        onQuestionChange(question.copy(number = value))
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("题号") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = question.category,
                    onValueChange = { value ->
                        onQuestionChange(question.copy(category = value))
                    },
                    modifier = Modifier.weight(1.4f),
                    label = { Text("分区/来源") },
                    singleLine = true
                )
            }
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuestionType.values().filter { it != QuestionType.CLOZE || question.type == QuestionType.CLOZE }.forEach { type ->
                    ReviewTypeChip(
                        text = typeLabel(type),
                        selected = question.type == type,
                        onClick = {
                            onQuestionChange(normalizeAfterTypeChange(question, type))
                        }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = question.question,
                onValueChange = { value ->
                    onQuestionChange(question.copy(question = value))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
                minLines = 6,
                label = { Text("题干") },
                textStyle = MaterialTheme.typography.bodyLarge
            )
        }

        if (question.images.isNotEmpty()) {
            GlassCard {
                Text(
                    text = "题目图片",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                NoticeCard("图片按导入文档中的位置自动绑定。资料分析类共享图片会引用到后续题目；请重点核对图片是否属于本题。", warning = false)
                Spacer(Modifier.height(12.dp))
                QuestionImagesBlock(question.images, maxPreviewHeight = 360.dp, showMeta = true)
                Spacer(Modifier.height(12.dp))
                ActionPillButton(
                    icon = Icons.Rounded.Delete,
                    text = "移除本题图片",
                    primary = false,
                    onClick = { showRemoveImagesConfirm = true }
                )
            }
        }

        if (question.type != QuestionType.CLOZE) GlassCard {
            Text(
                text = "选项",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(12.dp))
            if (question.options.isEmpty()) {
                NoticeCard("当前题目没有选项。判断题可以点击“补齐判断选项”，选择题可以点击“添加选项”。", warning = false)
                Spacer(Modifier.height(12.dp))
            }
            question.options.forEachIndexed { optionIndex, option ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = option.key,
                        onValueChange = { value ->
                            val updated = question.options.mapIndexed { currentIndex, item ->
                                if (currentIndex == optionIndex) item.copy(key = value.uppercase().take(2)) else item
                            }
                            onQuestionChange(question.copy(options = updated))
                        },
                        modifier = Modifier.width(74.dp),
                        label = { Text("项") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = option.text,
                        onValueChange = { value ->
                            val updated = question.options.mapIndexed { currentIndex, item ->
                                if (currentIndex == optionIndex) item.copy(text = value) else item
                            }
                            onQuestionChange(question.copy(options = updated))
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("选项内容") }
                    )
                }
                Spacer(Modifier.height(10.dp))
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionPillButton(
                    icon = Icons.Rounded.Add,
                    text = "添加选项",
                    primary = false,
                    onClick = {
                        val key = nextOptionKey(question.options)
                        onQuestionChange(question.copy(options = question.options + Option(key, "")))
                    }
                )
                ActionPillButton(
                    icon = Icons.Rounded.RemoveCircle,
                    text = "删除最后选项",
                    primary = false,
                    onClick = {
                        if (question.options.isNotEmpty()) {
                            showDeleteLastOptionConfirm = true
                        }
                    }
                )
                ActionPillButton(
                    icon = Icons.Rounded.CheckCircle,
                    text = "补齐判断选项",
                    primary = false,
                    onClick = {
                        onQuestionChange(
                            question.copy(
                                type = QuestionType.JUDGE,
                                options = defaultJudgeOptions(),
                                answer = if (question.answer.isEmpty()) listOf("A") else question.answer,
                                blankAnswers = emptyList(),
                                clozeItems = emptyList()
                            )
                        )
                    }
                )
            }
        }

        GlassCard {
            Text(
                text = "答案与解析",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "单选 A，多选 ABC，判断 正确/错误；多空填空可逐空配置主答案与备选答案。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            val detectedBlankCount = MultiBlankSupport.countExplicitBlanks(question.question)
            if (question.type == QuestionType.CLOZE) {
                ClozeAnswerEditor(question = question, onChange = onQuestionChange)
            } else if (question.type == QuestionType.BLANK && question.blankAnswers.isNotEmpty()) {
                MultiBlankAnswerEditor(
                    blankAnswers = question.blankAnswers,
                    detectedBlankCount = detectedBlankCount,
                    onChange = { groups -> onQuestionChange(MultiBlankSupport.withBlankAnswers(question, groups)) },
                    onDisable = {
                        onQuestionChange(
                            question.copy(
                                answer = MultiBlankSupport.compatibilityAnswer(question.blankAnswers),
                                blankAnswers = emptyList()
                            )
                        )
                    }
                )
            } else {
                OutlinedTextField(
                    value = answerInputText(question),
                    onValueChange = { value ->
                        onQuestionChange(
                            question.copy(
                                answer = parseReviewAnswer(value, question.type),
                                blankAnswers = emptyList()
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("答案") },
                    singleLine = question.type != QuestionType.SHORT,
                    minLines = if (question.type == QuestionType.SHORT) 6 else 1,
                    maxLines = if (question.type == QuestionType.SHORT) 16 else 1
                )
                if (question.type == QuestionType.BLANK && detectedBlankCount > 1) {
                    Spacer(Modifier.height(10.dp))
                    ActionPillButton(
                        icon = Icons.Rounded.Add,
                        text = "启用多空答案",
                        primary = false,
                        onClick = {
                            onQuestionChange(
                                MultiBlankSupport.withBlankAnswers(
                                    question,
                                    MultiBlankSupport.initialGroups(question.question, question.answer)
                                )
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = question.analysis,
                onValueChange = { value ->
                    onQuestionChange(question.copy(analysis = value))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                minLines = 5,
                label = { Text("解析") },
                textStyle = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(10.dp))
            AiAnalysisFillPanel(
                question = question,
                currentAnalysis = question.analysis,
                onApplyAnalysis = { value ->
                    onQuestionChange(question.copy(analysis = value))
                }
            )
        }

        GlassCard {
            Text(
                text = "危险操作",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "误识别的说明、页眉页脚或碎片，可删除本题。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            ActionPillButton(
                icon = Icons.Rounded.Delete,
                text = "删除本题",
                primary = false,
                onClick = { showDeleteQuestionConfirm = true }
            )
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiReviewSuggestionCard(
    suggestion: AiReviewSuggestion,
    onApply: () -> Unit
) {
    val riskText = when (suggestion.riskLevel.lowercase()) {
        "auto_safe" -> "低风险"
        "hard_error" -> "硬错误"
        else -> "需确认"
    }
    val issueText = suggestion.issueTypes.takeIf { it.isNotEmpty() }?.joinToString("、").orEmpty()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = ShirohaColors.CardWhite62,
        border = BorderStroke(ShirohaDimens.Hairline, ShirohaColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = buildString {
                    append("AI 建议")
                    append(" · ").append(riskText)
                    if (suggestion.confidence > 0.0) append(" · 置信度 ").append((suggestion.confidence * 100).toInt()).append("%")
                    if (issueText.isNotBlank()) append(" · ").append(issueText)
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            if (suggestion.reason.isNotBlank()) {
                Text(
                    text = suggestion.reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (suggestion.suggestion.isNotBlank()) {
                Text(
                    text = "建议：${suggestion.suggestion}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val applySummary = aiSuggestionApplySummary(suggestion)
            if (applySummary.isNotBlank()) {
                Text(
                    text = "可采纳内容：$applySummary",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionPillButton(
                    icon = Icons.Rounded.CheckCircle,
                    text = if (canApplyAiSuggestion(suggestion)) "采纳 AI 建议" else "仅提示，需手动处理",
                    primary = canApplyAiSuggestion(suggestion),
                    enabled = canApplyAiSuggestion(suggestion),
                    onClick = onApply
                )
            }
        }
    }
}


internal data class AiRefactorApplyResult(
    val refactorResult: AiRefactorResult,
    val reparsedResult: ImportResult?
)

internal fun shouldShowAiStatusInImport(text: String): Boolean {
    return text.startsWith("AI ") ||
        text.startsWith("AI核对") ||
        text.startsWith("AI解析") ||
        text.startsWith("AI补解析") ||
        text.contains("AI 重构") ||
        text.contains("AI 核对") ||
        text.contains("AI 解析") ||
        text.contains("AI 补解析")
}


internal fun aiRefactorImportWarnings(
    notes: List<String>,
    baseMessage: String = "AI重构已生成新的待核对结果，请人工确认题量、题干、选项、答案和解析后再保存。"
): List<ImportWarning> {
    val base = listOf(
        ImportWarning(
            level = WarningLevel.WARNING,
            questionNumber = null,
            message = baseMessage
        )
    )
    val noteWarnings = notes.take(10).map { note ->
        ImportWarning(
            level = WarningLevel.WARNING,
            questionNumber = null,
            message = "AI重构提示：$note"
        )
    }
    return dedupeImportWarnings(base + noteWarnings)
}

internal fun aiSuggestionsForQuestion(
    question: Question,
    suggestions: List<AiReviewSuggestion>
): List<AiReviewSuggestion> {
    return suggestions.filter { it.questionId == question.id && isActionableAiSuggestion(it) }
}

private fun isHardErrorAiSuggestion(suggestion: AiReviewSuggestion): Boolean {
    return suggestion.riskLevel.equals("hard_error", ignoreCase = true)
}

private fun isNeedHumanReviewAiSuggestion(suggestion: AiReviewSuggestion): Boolean {
    return isActionableAiSuggestion(suggestion) && (
        suggestion.needHumanReview ||
            !canApplyAiSuggestion(suggestion) ||
            (suggestion.riskLevel.equals("needs_confirm", ignoreCase = true) || suggestion.riskLevel.equals("needs_review", ignoreCase = true))
        )
}

private fun importPreviewQuestionTags(
    question: Question,
    aiSuggestions: List<AiReviewSuggestion>,
    aiReviewedQuestionIds: List<String>,
    aiAnalyzedQuestionIds: List<String>,
    aiAnalysisAppliedQuestionIds: List<String>
): String {
    val tags = mutableListOf<String>()
    if (shouldApplyAiAnalysis(question)) tags += "缺/短解析"
    if (question.id in aiReviewedQuestionIds.toSet()) tags += "AI已核对"
    if (question.id in aiReviewedQuestionIds.toSet() && aiSuggestions.isEmpty()) tags += "未发现重点问题"
    if (question.id in aiAnalyzedQuestionIds.toSet()) tags += "AI已尝试解析"
    if (question.id in aiAnalysisAppliedQuestionIds.toSet()) tags += "AI已补解析"
    if (aiSuggestions.isNotEmpty()) tags += "AI建议"
    if (aiSuggestions.any(::canApplyAiSuggestion)) tags += "可采纳"
    if (aiSuggestions.any(::isNeedHumanReviewAiSuggestion)) tags += "需确认"
    if (aiSuggestions.any(::isHardErrorAiSuggestion)) tags += "AI硬错误"
    return tags.distinct().joinToString(" · ")
}

private fun analysisStatusText(
    question: Question,
    aiAnalyzedQuestionIds: List<String>,
    aiAnalysisAppliedQuestionIds: List<String>
): String {
    val parts = mutableListOf<String>()
    if (shouldApplyAiAnalysis(question)) parts += "当前仍缺少有效解析或解析偏短"
    if (question.id in aiAnalyzedQuestionIds.toSet()) parts += "AI 已尝试解析本题"
    if (question.id in aiAnalysisAppliedQuestionIds.toSet()) parts += "AI 已写入补充解析，保存前请人工确认"
    if (parts.isEmpty()) parts += "当前解析长度基本正常"
    return parts.joinToString("；")
}

private fun suggestionsToImportWarnings(
    suggestions: List<AiReviewSuggestion>,
    questions: List<Question>
): List<ImportWarning> {
    val questionById = questions.associateBy { it.id }
    return suggestions
        .filter(::isActionableAiSuggestion)
        .mapNotNull { suggestion ->
            val question = questionById[suggestion.questionId] ?: return@mapNotNull null
            val issueText = suggestion.issueTypes.takeIf { it.isNotEmpty() }?.joinToString("、").orEmpty()
            val message = buildString {
                append("AI建议")
                if (issueText.isNotBlank()) append("[").append(issueText).append("]")
                if (suggestion.reason.isNotBlank()) append("：").append(suggestion.reason)
                if (suggestion.suggestion.isNotBlank()) append("；建议：").append(suggestion.suggestion)
                val applySummary = aiSuggestionApplySummary(suggestion)
                if (applySummary.isNotBlank()) {
                    append(if (canApplyAiSuggestion(suggestion)) "；可采纳：" else "；建议内容：")
                    append(applySummary)
                }
                append("；").append(AI_WARNING_ID_MARKER).append(question.id)
            }
            val hard = suggestion.status.equals("error", ignoreCase = true) ||
                suggestion.riskLevel.equals("hard_error", ignoreCase = true)
            ImportWarning(
                level = if (hard) WarningLevel.ERROR else WarningLevel.WARNING,
                questionNumber = question.number,
                message = message.ifBlank { "AI 建议人工确认本题；$AI_WARNING_ID_MARKER${question.id}" }
            )
        }
}

private fun importWarningSummaryText(warning: ImportWarning, questions: List<Question>): String {
    val question = questions.firstOrNull { warningBelongsToQuestion(warning, it) }
    val prefix = if (question != null) {
        buildString {
            append("第 ")
            append(question.number.ifBlank { warning.questionNumber ?: "-" })
            append(" 题")
            append(" · ")
            append(typeLabel(question.type))
            val category = question.category.trim()
            if (category.isNotBlank()) {
                append(" · ")
                append(category)
            }
        }
    } else if (warning.questionNumber.isNullOrBlank()) {
        "全局提示"
    } else {
        "第 ${warning.questionNumber} 题"
    }
    return "$prefix：${displayImportWarningMessage(warning.message)}"
}

private fun mergeAiWarnings(
    currentWarnings: List<ImportWarning>,
    aiWarnings: List<ImportWarning>,
    processedQuestions: List<Question>
): List<ImportWarning> {
    val processedIds = processedQuestions.map { it.id }.toSet()
    val processedNumbers = processedQuestions.map { normalizeQuestionNumber(it.number) }.toSet()
    val keptWarnings = currentWarnings.filterNot { warning ->
        if (!isAiImportWarning(warning)) return@filterNot false
        val warningQuestionId = aiWarningQuestionId(warning)
        if (warningQuestionId != null) warningQuestionId in processedIds
        else normalizeQuestionNumber(warning.questionNumber.orEmpty()) in processedNumbers
    }
    return dedupeImportWarnings(keptWarnings + aiWarnings)
}

private fun dedupeImportWarnings(warnings: List<ImportWarning>): List<ImportWarning> {
    val seen = mutableSetOf<String>()
    return warnings.filter { warning ->
        val key = listOf(
            warning.level.name,
            normalizeQuestionNumber(warning.questionNumber.orEmpty()),
            importWarningQuestionId(warning) ?: aiWarningQuestionId(warning).orEmpty(),
            normalizeImportWarningForDedupe(warning.message)
        ).joinToString("|")
        seen.add(key)
    }
}

internal fun refreshImportWarningsForQuestions(
    currentWarnings: List<ImportWarning>,
    questions: List<Question>
): List<ImportWarning> {
    val preservedWarnings = currentWarnings.filterNot(::isReplaceableLocalImportWarning)
    return dedupeImportWarnings(
        preservedWarnings + validateQuestionsWithIdMarkers(questions) + duplicateQuestionNumberWarnings(questions)
    )
}

private fun validateQuestionsWithIdMarkers(questions: List<Question>): List<ImportWarning> {
    return questions.flatMap { question ->
        ImportValidator.validate(listOf(question)).map { warning ->
            warning.copy(message = warning.message.withImportWarningQuestionId(question.id))
        }
    }
}

private fun String.withImportWarningQuestionId(questionId: String): String {
    return "${displayImportWarningMessage(this)}；$IMPORT_WARNING_ID_MARKER$questionId"
}

private fun isReplaceableLocalImportWarning(warning: ImportWarning): Boolean {
    val message = displayImportWarningMessage(warning.message)
    return message in replaceableLocalImportWarningMessages ||
        message.startsWith("同一分区/题型内题号重复") ||
        isMultiBlankLocalWarning(message)
}

private fun isMultiBlankLocalWarning(message: String): Boolean {
    return (message.contains("个题空") && (
        message.contains("未识别逐空答案") ||
            message.contains("答案数量无法对应") ||
            message.contains("当前配置了")
        )) || message == "多空填空题存在未配置答案的题空"
}

private val replaceableLocalImportWarningMessages = setOf(
    "题干为空",
    "单选题缺少足够选项",
    "单选题未识别到答案",
    "单选题出现多个答案",
    "多选题缺少足够选项",
    "多选题未识别到答案",
    "答案选项不在当前题目选项范围内",
    "判断题缺少对/错选项，已尝试自动补全",
    "判断题未识别到答案",
    "判断题答案不是标准对/错标记",
    "主观题未识别到参考答案"
)

private fun normalizeImportWarningForDedupe(message: String): String {
    return displayImportWarningMessage(message)
        .replace(Regex("\\s+"), "")
        .trim('；', ';', '。', ' ', '\n', '\t')
}

internal fun isAiImportWarning(warning: ImportWarning): Boolean {
    return warning.message.startsWith("AI建议") || warning.message.startsWith("AI 建议")
}

private fun aiWarningQuestionId(warning: ImportWarning): String? {
    return markerValue(warning.message, AI_WARNING_ID_MARKER)
}

private fun importWarningQuestionId(warning: ImportWarning): String? {
    return markerValue(warning.message, IMPORT_WARNING_ID_MARKER)
}

private fun markerValue(message: String, marker: String): String? {
    val markerIndex = message.indexOf(marker)
    if (markerIndex < 0) return null
    return message.substring(markerIndex + marker.length)
        .substringBefore(' ')
        .substringBefore('；')
        .substringBefore(';')
        .trim()
        .takeIf { it.isNotBlank() }
}

private fun warningBelongsToQuestion(warning: ImportWarning, question: Question): Boolean {
    val warningQuestionId = importWarningQuestionId(warning) ?: aiWarningQuestionId(warning)
    if (warningQuestionId != null) return warningQuestionId == question.id
    return normalizeQuestionNumber(warning.questionNumber.orEmpty()) == normalizeQuestionNumber(question.number)
}

internal fun aiWarningBelongsToQuestion(warning: ImportWarning, question: Question): Boolean {
    return warningBelongsToQuestion(warning, question)
}

private fun displayImportWarningMessage(message: String): String {
    val markerIndex = listOf(
        message.indexOf(AI_WARNING_ID_MARKER),
        message.indexOf(IMPORT_WARNING_ID_MARKER)
    ).filter { it >= 0 }.minOrNull() ?: return message
    return message.substring(0, markerIndex).trimEnd('；', ';', ' ', '\n', '\t')
}

internal fun canApplyAiSuggestion(suggestion: AiReviewSuggestion): Boolean {
    return suggestion.canApply && !suggestion.riskLevel.equals("hard_error", ignoreCase = true)
}

internal fun isActionableAiSuggestion(suggestion: AiReviewSuggestion): Boolean {
    val hasStructuredSuggestion = suggestion.suggestedType != null ||
        suggestion.suggestedAnswer.isNotEmpty() ||
        suggestion.suggestedQuestion != null ||
        suggestion.suggestedOptions.isNotEmpty() ||
        suggestion.suggestedAnalysis != null
    val pureOk = suggestion.status.equals("ok", ignoreCase = true) &&
        suggestion.issueTypes.isEmpty() &&
        !suggestion.needHumanReview &&
        !canApplyAiSuggestion(suggestion) &&
        !hasStructuredSuggestion
    return !pureOk && (
        !suggestion.status.equals("ok", ignoreCase = true) ||
            suggestion.needHumanReview ||
            canApplyAiSuggestion(suggestion) ||
            suggestion.issueTypes.isNotEmpty() ||
            hasStructuredSuggestion
        )
}

private fun mergeAiReviewSuggestions(
    current: List<AiReviewSuggestion>,
    incoming: List<AiReviewSuggestion>,
    processedQuestions: List<Question>
): List<AiReviewSuggestion> {
    val processedIds = processedQuestions.map { it.id }.toSet()
    val kept = current.filterNot { it.questionId in processedIds }
    return kept + incoming.filter(::isActionableAiSuggestion)
}

private fun aiSuggestionApplySummary(suggestion: AiReviewSuggestion): String {
    val parts = mutableListOf<String>()
    suggestion.suggestedType?.let { parts += "题型→${suggestedTypeLabel(it)}" }
    if (suggestion.suggestedAnswer.isNotEmpty()) parts += "答案→${suggestion.suggestedAnswer.joinToString("")}"
    if (suggestion.suggestedQuestion != null) parts += "题干"
    if (suggestion.suggestedOptions.isNotEmpty()) parts += "选项 ${suggestion.suggestedOptions.size} 项"
    if (suggestion.suggestedAnalysis != null) parts += "解析"
    return parts.joinToString("、")
}

private fun suggestedTypeLabel(type: String): String = when (type.lowercase()) {
    "single" -> "单选题"
    "multiple" -> "多选题"
    "judge" -> "判断题"
    "blank" -> "填空题"
    "short" -> "简答题"
    else -> type
}

internal fun applyAiReviewSuggestion(question: Question, suggestion: AiReviewSuggestion): Question {
    // 复合题必须逐空校验，普通单题 AI 建议不能覆盖其答案结构。
    if (question.type == QuestionType.CLOZE) return question
    var next = question
    suggestion.suggestedType?.let { typeText ->
        suggestedQuestionType(typeText)?.let { targetType ->
            next = normalizeAfterTypeChange(next, targetType)
        }
    }
    suggestion.suggestedQuestion?.let { suggestedQuestion ->
        next = next.copy(question = suggestedQuestion)
    }
    if (suggestion.suggestedOptions.isNotEmpty()) {
        next = next.copy(options = suggestion.suggestedOptions)
    } else if (next.type == QuestionType.JUDGE && next.options.isEmpty()) {
        next = next.copy(options = defaultJudgeOptions())
    }
    if (suggestion.suggestedAnswer.isNotEmpty()) {
        next = next.copy(
            answer = normalizeSuggestedAnswer(suggestion.suggestedAnswer, next.type),
            blankAnswers = emptyList()
        )
    }
    suggestion.suggestedAnalysis?.let { suggestedAnalysis ->
        next = next.copy(analysis = suggestedAnalysis)
    }
    return next
}

private fun suggestedQuestionType(type: String): QuestionType? = when (type.trim().lowercase()) {
    "single", "单选", "单选题" -> QuestionType.SINGLE
    "multiple", "multi", "多选", "多选题" -> QuestionType.MULTIPLE
    "judge", "true_false", "判断", "判断题" -> QuestionType.JUDGE
    "blank", "填空", "填空题" -> QuestionType.BLANK
    "short", "essay", "简答", "简答题" -> QuestionType.SHORT
    else -> null
}

private fun normalizeSuggestedAnswer(answer: List<String>, type: QuestionType): List<String> {
    val normalized = answer
        .flatMap { item -> item.split(',', '，', '、', '/', ' ') }
        .map { it.trim().uppercase() }
        .filter { it.isNotBlank() }
    return when (type) {
        QuestionType.SINGLE -> normalized.take(1)
        QuestionType.JUDGE -> normalized.map { value ->
            when (value) {
                "正确", "对", "TRUE", "T" -> "A"
                "错误", "错", "FALSE", "F" -> "B"
                else -> value.take(1)
            }
        }.take(1)
        QuestionType.MULTIPLE -> normalized.distinct().sorted()
        else -> normalized
    }
}

private fun analysisTargetQuestions(
    questions: List<Question>,
    anomalyQuestions: List<Question>,
    onlyAnomaly: Boolean
): List<Question> {
    val source = if (onlyAnomaly) anomalyQuestions else questions
    return source.filter(::shouldApplyAiAnalysis)
}

internal fun shouldApplyAiAnalysis(question: Question): Boolean {
    val clean = question.analysis.trim()
    val missingOrShortAnalysis = clean.isBlank() || clean.length < 20 || clean == "无" || clean == "暂无解析"
    val subjectiveMissingAnswer = question.type == QuestionType.SHORT && question.answer.isEmpty() && question.options.isEmpty()
    return missingOrShortAnalysis || subjectiveMissingAnswer
}

internal fun applyAiAnalysisSuggestion(question: Question, generatedAnalysis: String): Question {
    val clean = generatedAnalysis.trim()
    if (clean.isBlank()) return question
    return if (question.type == QuestionType.SHORT && question.answer.isEmpty() && question.options.isEmpty()) {
        question.copy(
            answer = listOf(clean),
            analysis = clean
        )
    } else {
        question.copy(analysis = clean)
    }
}



private fun duplicateQuestionNumberWarnings(questions: List<Question>): List<ImportWarning> {
    val duplicateGroups = questions
        .filter { it.number.trim().isNotBlank() }
        .groupBy { duplicateQuestionNumberScopeKey(it) }
        .filterValues { it.size > 1 }
    return duplicateGroups.values.flatten().map { question ->
        ImportWarning(
            level = WarningLevel.WARNING,
            questionNumber = question.number,
            message = "同一分区/题型内题号重复：建议人工确认。导入预览已按内部题目ID区分，避免仅按题号混淆。；$IMPORT_WARNING_ID_MARKER${question.id}"
        )
    }
}

private fun duplicateQuestionNumberScopeKey(question: Question): String {
    return listOf(
        normalizeQuestionCategoryScope(question.category),
        question.type.name,
        normalizeQuestionNumber(question.number)
    ).joinToString("|")
}

private fun normalizeQuestionCategoryScope(category: String): String {
    return category.trim().replace(Regex("""\s+"""), " ")
}

private fun normalizeQuestionNumber(number: String): String {
    val clean = number.trim()
    val trimmedZero = clean.trimStart('0')
    return trimmedZero.ifBlank { clean }
}

internal enum class ReviewFilter {
    ALL,
    ANOMALY,
    NO_ANSWER,
    MISSING_ANALYSIS,
    IMAGE,
    HARD_ERROR,
    AI_REVIEWED,
    AI_SUGGESTION,
    AI_APPLICABLE,
    AI_NEED_REVIEW,
    AI_HARD_ERROR,
    AI_ANALYZED
}

internal fun reviewFilterFromName(name: String): ReviewFilter {
    return runCatching { ReviewFilter.valueOf(name) }.getOrDefault(ReviewFilter.ALL)
}

internal fun reviewFilterLabel(filter: ReviewFilter): String = when (filter) {
    ReviewFilter.ALL -> "全部"
    ReviewFilter.ANOMALY -> "仅异常"
    ReviewFilter.NO_ANSWER -> "仅无答案"
    ReviewFilter.MISSING_ANALYSIS -> "缺/短解析"
    ReviewFilter.IMAGE -> "仅图片题"
    ReviewFilter.HARD_ERROR -> "仅硬错误"
    ReviewFilter.AI_REVIEWED -> "AI已核对"
    ReviewFilter.AI_SUGGESTION -> "仅AI建议"
    ReviewFilter.AI_APPLICABLE -> "仅可采纳"
    ReviewFilter.AI_NEED_REVIEW -> "仅需确认"
    ReviewFilter.AI_HARD_ERROR -> "AI硬错误"
    ReviewFilter.AI_ANALYZED -> "AI已补解析"
}

private fun reviewFilterCount(
    questions: List<Question>,
    warnings: List<ImportWarning>,
    aiSuggestions: List<AiReviewSuggestion> = emptyList(),
    aiReviewedQuestionIds: List<String> = emptyList(),
    aiAnalyzedQuestionIds: List<String> = emptyList(),
    aiAnalysisAppliedQuestionIds: List<String> = emptyList(),
    filter: ReviewFilter
): Int {
    if (filter == ReviewFilter.ALL) return questions.size
    return questions.indices.count { index ->
        val question = questions[index]
        questionMatchesFilter(
            question = question,
            warnings = warningsForQuestion(question, warnings),
            filter = filter,
            aiSuggestions = aiSuggestionsForQuestion(question, aiSuggestions),
            aiReviewedQuestionIds = aiReviewedQuestionIds,
            aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
            aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds
        )
    }
}

internal fun firstMatchingQuestionIndex(
    questions: List<Question>,
    warnings: List<ImportWarning>,
    aiSuggestions: List<AiReviewSuggestion> = emptyList(),
    aiReviewedQuestionIds: List<String> = emptyList(),
    aiAnalyzedQuestionIds: List<String> = emptyList(),
    aiAnalysisAppliedQuestionIds: List<String> = emptyList(),
    filter: ReviewFilter
): Int? {
    if (filter == ReviewFilter.ALL) return questions.indices.firstOrNull()
    return questions.indices.firstOrNull { index ->
        val question = questions[index]
        questionMatchesFilter(
            question = question,
            warnings = warningsForQuestion(question, warnings),
            filter = filter,
            aiSuggestions = aiSuggestionsForQuestion(question, aiSuggestions),
            aiReviewedQuestionIds = aiReviewedQuestionIds,
            aiAnalyzedQuestionIds = aiAnalyzedQuestionIds,
            aiAnalysisAppliedQuestionIds = aiAnalysisAppliedQuestionIds
        )
    }
}

internal fun warningsForQuestion(question: Question, warnings: List<ImportWarning>): List<ImportWarning> {
    return dedupeImportWarnings(
        warnings.filter { warning ->
            warningBelongsToQuestion(warning, question)
        }
    )
}

internal fun questionMatchesFilter(
    question: Question,
    warnings: List<ImportWarning>,
    filter: ReviewFilter,
    aiSuggestions: List<AiReviewSuggestion> = emptyList(),
    aiReviewedQuestionIds: List<String> = emptyList(),
    aiAnalyzedQuestionIds: List<String> = emptyList(),
    aiAnalysisAppliedQuestionIds: List<String> = emptyList()
): Boolean {
    return when (filter) {
        ReviewFilter.ALL -> true
        ReviewFilter.ANOMALY -> hasReviewAnomaly(question, warnings)
        ReviewFilter.NO_ANSWER -> question.answer.isEmpty()
        ReviewFilter.MISSING_ANALYSIS -> shouldApplyAiAnalysis(question)
        ReviewFilter.IMAGE -> question.images.isNotEmpty()
        ReviewFilter.HARD_ERROR -> hasHardReviewError(question, warnings)
        ReviewFilter.AI_REVIEWED -> question.id in aiReviewedQuestionIds.toSet()
        ReviewFilter.AI_SUGGESTION -> aiSuggestions.any(::isActionableAiSuggestion)
        ReviewFilter.AI_APPLICABLE -> aiSuggestions.any(::canApplyAiSuggestion)
        ReviewFilter.AI_NEED_REVIEW -> aiSuggestions.any(::isNeedHumanReviewAiSuggestion)
        ReviewFilter.AI_HARD_ERROR -> aiSuggestions.any(::isHardErrorAiSuggestion)
        ReviewFilter.AI_ANALYZED -> question.id in aiAnalysisAppliedQuestionIds.toSet()
    }
}

private fun hasReviewAnomaly(question: Question, warnings: List<ImportWarning>): Boolean {
    return hasSoftReviewWarning(question, warnings) || hasHardReviewError(question, warnings)
}

private fun hasSoftReviewWarning(question: Question, warnings: List<ImportWarning>): Boolean {
    val hasWarning = warnings.any { it.level == WarningLevel.WARNING }
    val choiceType = question.type in listOf(QuestionType.SINGLE, QuestionType.MULTIPLE)
    val optionCountWarning = choiceType && question.options.size == 1
    return hasWarning || question.answer.isEmpty() || optionCountWarning
}

private fun hasHardReviewError(question: Question, warnings: List<ImportWarning>): Boolean {
    if (warnings.any { it.level == WarningLevel.ERROR }) return true
    if (question.question.isBlank()) return true
    val choiceType = question.type in listOf(QuestionType.SINGLE, QuestionType.MULTIPLE)
    if (choiceType && question.options.isEmpty()) return true
    if (question.type == QuestionType.SINGLE && question.answer.size > 1) return true
    if (choiceType && question.answer.isNotEmpty()) {
        val optionKeys = question.options.map { it.key.uppercase() }.toSet()
        if (optionKeys.isNotEmpty() && question.answer.any { it.uppercase() !in optionKeys }) return true
    }
    if (question.type == QuestionType.JUDGE && question.answer.isNotEmpty()) {
        val allowed = setOf("A", "B", "正确", "错误", "对", "错")
        if (question.answer.any { it.uppercase() !in allowed }) return true
    }
    return false
}

private fun previousIndexInList(indices: List<Int>, currentIndex: Int): Int? {
    if (indices.isEmpty()) return null
    return indices.lastOrNull { it < currentIndex } ?: indices.lastOrNull()
}

private fun nextIndexInList(indices: List<Int>, currentIndex: Int): Int? {
    if (indices.isEmpty()) return null
    return indices.firstOrNull { it > currentIndex } ?: indices.firstOrNull()
}

@Composable
private fun ReviewFilteredJumpList(
    questions: List<Question>,
    indices: List<Int>,
    currentIndex: Int,
    warnings: List<ImportWarning>,
    onIndexChange: (Int) -> Unit,
    onEditQuestion: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier = modifier) {
        Text(
            text = "当前筛选列表",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        val pageSize = 5
        val currentPosition = indices.indexOf(currentIndex).takeIf { it >= 0 } ?: 0
        val pageStart = (currentPosition / pageSize) * pageSize
        val pageEnd = (pageStart + pageSize).coerceAtMost(indices.size)
        val pageIndices = indices.subList(pageStart, pageEnd)

        pageIndices.forEach { index ->
            val question = questions[index]
            val warningCount = warningsForQuestion(question, warnings).count { it.level != WarningLevel.NORMAL }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ShirohaRadius.Md),
                color = if (index == currentIndex) ShirohaColors.BrandPrimarySoft else ShirohaColors.CardWhite78,
                border = BorderStroke(
                    1.dp,
                    if (index == currentIndex) ShirohaColors.LineSelected else ShirohaColors.LineStrong
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .shirohaNoRippleClickable { onIndexChange(index) }
                    ) {
                        Text(
                            text = "第 ${index + 1} 题 · ${typeLabel(question.type)} · 答案：${answerDisplayText(question)}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = question.question.ifBlank { "题干为空" }.take(70),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (warningCount > 0) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "提示 $warningCount 条",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    ReviewCompactButton(
                        icon = Icons.Rounded.Edit,
                        text = "编辑",
                        onClick = { onEditQuestion(index) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (indices.size > pageSize) {
            NoticeCard(
                "当前筛选共有 ${indices.size} 题，正在显示第 ${pageStart + 1}-${pageEnd} 条；可用“上一条 / 下一条”继续核对。",
                warning = false
            )
        }
    }
}

private fun normalizeAfterTypeChange(question: Question, type: QuestionType): Question {
    return when (type) {
        QuestionType.JUDGE -> question.copy(
            type = type,
            options = if (question.options.isEmpty()) defaultJudgeOptions() else question.options,
            answer = normalizeJudgeAnswer(question.answer),
            blankAnswers = emptyList(),
            clozeItems = emptyList()
        )
        QuestionType.SINGLE,
        QuestionType.MULTIPLE -> question.copy(type = type, blankAnswers = emptyList(), clozeItems = emptyList())
        QuestionType.CLOZE -> question.copy(type = type, options = emptyList(), blankAnswers = emptyList())
        QuestionType.BLANK -> question.copy(type = type, clozeItems = emptyList())
        QuestionType.SHORT -> question.copy(type = type, blankAnswers = emptyList(), clozeItems = emptyList())
    }
}

private fun normalizeJudgeAnswer(answer: List<String>): List<String> {
    if (answer.isEmpty()) return emptyList()
    return answer.mapNotNull { value ->
        when (value.trim().uppercase()) {
            "A", "正确", "对", "是", "TRUE", "T", "√", "✓", "✔", "✅", "☑" -> "A"
            "B", "错误", "错", "否", "FALSE", "F", "×", "X", "✘", "✖", "❌", "❎" -> "B"
            else -> value.trim().takeIf { it.isNotBlank() }
        }
    }
}

private fun defaultJudgeOptions(): List<Option> = listOf(
    Option("A", "正确"),
    Option("B", "错误")
)

private fun nextOptionKey(options: List<Option>): String {
    val used = options.map { it.key.uppercase() }.toSet()
    return ('A'..'H').firstOrNull { it.toString() !in used }?.toString() ?: "${options.size + 1}"
}

private fun parseReviewAnswer(text: String, type: QuestionType): List<String> {
    val clean = if (type == QuestionType.SHORT) normalizeMultilineEditorText(text) else text.trim()
    if (clean.isBlank()) return emptyList()

    if (type == QuestionType.BLANK || type == QuestionType.SHORT) return listOf(clean)

    if (type == QuestionType.JUDGE) {
        normalizeJudgeAnswer(listOf(clean)).takeIf { it.isNotEmpty() }?.let { return it }
    }

    val compactLetters = clean.uppercase().replace(Regex("[\\s,，、/／;；]+"), "")
    if (compactLetters.matches(Regex("^[A-H]{1,8}$"))) {
        return compactLetters.map { it.toString() }.distinct()
    }

    return clean
        .replace("，", ",")
        .replace("、", ",")
        .replace("/", ",")
        .replace("／", ",")
        .replace("；", ",")
        .replace(";", ",")
        .split(Regex("[\\s,]+"))
        .map { token -> token.trim() }
        .filter { it.isNotBlank() }
        .flatMap { token ->
            if (token.uppercase().matches(Regex("^[A-H]{2,8}$"))) {
                token.uppercase().map { it.toString() }
            } else {
                normalizeJudgeAnswer(listOf(token)).ifEmpty { listOf(token.uppercase()) }
            }
        }
        .distinct()
}

private fun normalizeMultilineEditorText(value: String): String {
    val normalized = value.replace("\r\n", "\n").replace('\r', '\n')
    if ('\n' !in normalized && '\t' !in normalized && "```" !in normalized) return normalized.trim()
    val rows = normalized.split('\n').toMutableList()
    while (rows.isNotEmpty() && rows.first().isBlank()) rows.removeAt(0)
    while (rows.isNotEmpty() && rows.last().isBlank()) rows.removeAt(rows.lastIndex)
    return rows.joinToString("\n")
}

private fun answerInputText(question: Question): String {
    if (question.type == QuestionType.JUDGE && question.answer.size == 1) {
        return when (question.answer.first().trim().uppercase()) {
            "A", "正确", "对", "是", "TRUE", "T", "√", "✓", "✔", "✅", "☑" -> "正确"
            "B", "错误", "错", "否", "FALSE", "F", "×", "X", "✘", "✖", "❌", "❎" -> "错误"
            else -> question.answer.first()
        }
    }
    return question.answer.joinToString(if (question.type == QuestionType.SHORT) "\n\n" else ",")
}

private fun answerDisplayText(question: Question): String {
    if (question.type == QuestionType.CLOZE) return ClozeSupport.answerSummary(question)
    if (MultiBlankSupport.hasStructuredAnswers(question)) {
        return MultiBlankSupport.expectedAnswerText(question.blankAnswers)
    }
    val value = answerInputText(question)
    return value.ifBlank { "未识别答案" }
}

private fun typeLabel(type: QuestionType): String = when (type) {
    QuestionType.SINGLE -> "单选题"
    QuestionType.MULTIPLE -> "多选题"
    QuestionType.JUDGE -> "判断题"
    QuestionType.CLOZE -> "完形填空"
    QuestionType.BLANK -> "填空题"
    QuestionType.SHORT -> "简答题"
}

private fun queryFileName(context: Context, uri: Uri): String {
    val cursor = context.contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        val index = it.getColumnIndex("_display_name")
        if (index >= 0 && it.moveToFirst()) {
            return it.getString(index) ?: "未命名文件"
        }
    }
    return uri.lastPathSegment ?: "未命名文件"
}

private data class ImportFileSizeCheck(
    val warnMessage: String? = null,
    val blockMessage: String? = null
)

private fun checkImportFileSize(context: Context, uri: Uri, fileName: String): ImportFileSizeCheck {
    val size = queryFileSize(context, uri) ?: return ImportFileSizeCheck()
    return when {
        size > IMPORT_FILE_BLOCK_BYTES -> ImportFileSizeCheck(
            blockMessage = "文件过大：$fileName（约 ${formatFileSize(size)}）。建议先压缩图片、拆分题库，或改用标准文本/Excel/JSON 导入。"
        )
        size > IMPORT_FILE_WARN_BYTES -> ImportFileSizeCheck(
            warnMessage = "文件较大：$fileName（约 ${formatFileSize(size)}），含大图或复杂 Word 内容时可能读取较慢。"
        )
        else -> ImportFileSizeCheck()
    }
}

private fun queryFileSize(context: Context, uri: Uri): Long? {
    val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
    cursor?.use {
        val index = it.getColumnIndex(OpenableColumns.SIZE)
        if (index >= 0 && it.moveToFirst()) {
            val size = it.getLong(index)
            if (size > 0) return size
        }
    }
    return null
}

private fun formatFileSize(bytes: Long): String {
    val mb = bytes.toDouble() / 1024.0 / 1024.0
    return if (mb >= 10) {
        "${mb.roundToInt()} MB"
    } else {
        String.format(Locale.ROOT, "%.1f MB", mb)
    }
}

private fun readImportedContent(
    context: Context,
    uri: Uri,
    fileName: String
): QuestionImportAssetExtractor.DecodeResult {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: return QuestionImportAssetExtractor.DecodeResult.Failure("文件无法读取，请确认文件仍可访问。")
    return QuestionImportAssetExtractor.decodeDetailed(context, bytes, fileName)
}

private fun readImportedText(context: Context, uri: Uri, fileName: String): TextImportDecoder.DecodeResult {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: return TextImportDecoder.DecodeResult.Failure("文件无法读取，请确认文件仍可访问。")
    return TextImportDecoder.decodeDetailed(bytes, fileName)
}


private fun sampleAnswerText(): String = """
1. A
2. AB
3. 对
""".trimIndent()

internal enum class ImportSaveMode {
    NEW_BANK,
    APPEND_TO_BANK
}

internal fun defaultImportBankName(fileName: String): String {
    return fileName
        .takeIf { it.isNotBlank() && it != "未选择文件" }
        ?.substringBeforeLast('.')
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?: "导入题库"
}

