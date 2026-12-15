// Round 12.2：ImportScreen 拆分出的界面分区。
// 拆分目的：单个 Composable 方法体过大（v275+ 寄存器）会触发 ART VerifyError，
// 这里把顺序渲染的布局切成多个独立方法，每个方法只承担一段界面。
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
internal fun ImportHeader(ui: ImportUiState, actions: ImportActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { ui.importTopContentHeightPx = it.height },
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
    ) {
        ShirohaHeader(
            kicker = "Import",
            title = "导入题库",
            subtitle = ""
        )
        ImportSteps()
        Column(modifier = Modifier.fillMaxWidth()) {
            ImportTabRow(ui)
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
            )
            if (ui.importTab == 0) {
                FileImportSection(ui, actions)
            } else {
                PasteImportSection(ui)
            }
        }
        val generalStatusText = ui.statusText.takeIf { it.isNotBlank() && !shouldShowAiStatusInImport(it) }
        if (generalStatusText != null && (ui.isStatusWarn || !ui.isImportBusy)) {
            NoticeCard(generalStatusText, warning = ui.isStatusWarn)
        }
    }
}

@Composable
internal fun ImportSteps() {
    Text(
        text = "1 导入文件　·　2 核对结果　·　3 创建题库",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
internal fun ImportTabRow(ui: ImportUiState) {
    TabRow(
        selectedTabIndex = ui.importTab,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.primary,
        divider = {}
    ) {
        Tab(
            selected = ui.importTab == 0,
            onClick = { if (!ui.isImportBusy) ui.importTab = 0 },
            text = { Text("文件导入") }
        )
        Tab(
            selected = ui.importTab == 1,
            onClick = { if (!ui.isImportBusy) ui.importTab = 1 },
            text = { Text("粘贴导入") }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FileImportSection(ui: ImportUiState, actions: ImportActions) {
    val shouldPickAnswerFile = ui.useDualImport && ui.selectedFileName != "未选择文件"
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!ui.isImportBusy) {
                                if (shouldPickAnswerFile) {
                                    actions.pickAnswerFile()
                                } else {
                                    actions.pickBankFile()
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        enabled = !ui.isImportBusy
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileOpen,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (shouldPickAnswerFile) "选择答案文件" else "选择题库文件",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "支持 docx / txt / json / xlsx / csv",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (ui.useDualImport) {
                            "当前题库文件：${ui.selectedFileName}\n当前答案文件：${ui.selectedAnswerFileName}"
                        } else {
                            "当前文件：${ui.selectedFileName}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            enabled = !ui.isImportBusy,
                            onClick = { actions.pickAnki() },
                            label = { Text("导入 Anki 卡组") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        FilterChip(
                            selected = false,
                            enabled = !ui.isImportBusy,
                            onClick = actions.onOpenDocumentRecognition,
                            label = { Text("在线解析 PDF") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DocumentScanner,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        FilterChip(
                            selected = !ui.useDualImport,
                            enabled = !ui.isImportBusy,
                            onClick = {
                                ui.useDualImport = false
                                actions.clearParsedResult(false)
                                ui.statusText = "已切换到标准导入。"
                                ui.isStatusWarn = false
                            },
                            label = { Text("标准导入") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        FilterChip(
                            selected = ui.useDualImport,
                            enabled = !ui.isImportBusy,
                            onClick = {
                                ui.useDualImport = true
                                actions.clearParsedResult(false)
                                ui.statusText = "已切换到双文件导入。先选择题库文件，再选择答案文件。"
                                ui.isStatusWarn = false
                            },
                            label = { Text("双文件导入") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
}

@Composable
internal fun PasteImportSection(ui: ImportUiState) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (ui.useDualImport) {
                        "在下方“题目文本”中粘贴题库内容，答案文本可单独粘贴。"
                    } else {
                        "在下方文本框粘贴题库文本，支持标准题库格式。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
}

@Composable
internal fun ImportBusySection(ui: ImportUiState) {
    val isAiBatchActive = ui.aiBatchState?.status == AiImportBatchStatus.RUNNING ||
        ui.aiBatchState?.status == AiImportBatchStatus.STOPPING
    val activeBatchState = ui.aiBatchState
            if (isAiBatchActive && activeBatchState != null) {
                AiImportBatchProgressCard(
                    state = activeBatchState,
                    onStop = {
                        ui.aiStopRequested = true
                        ui.aiBatchState = ui.aiBatchState?.copy(
                            status = AiImportBatchStatus.STOPPING,
                            message = "当前批次完成后停止，不再发送下一批。"
                        )
                    },
                    onContinue = {}
                )
            } else {
                LoadingIllustration(
                    text = ui.busyText.ifBlank { "正在处理导入任务……" },
                    imageRes = R.drawable.illus_loading_state_webp
                )
            }
}

@Composable
internal fun ImportTextSection(ui: ImportUiState, actions: ImportActions) {
    val layoutDensity = LocalDensity.current
    val useAdaptiveInitialEditorHeight = !ui.isImportBusy &&
        !ui.useDualImport &&
        ui.importResult == null &&
        ui.rawText.isBlank() &&
        ui.selectedFileName == "未选择文件"
    val adaptiveInitialEditorHeight = if (
        useAdaptiveInitialEditorHeight &&
        ui.importViewportHeightPx > 0 &&
        ui.importTopContentHeightPx > 0 &&
        ui.importEditorHeaderHeightPx > 0
    ) {
        with(layoutDensity) {
            (ui.importViewportHeightPx - ui.importTopContentHeightPx - ui.importEditorHeaderHeightPx).toDp()
                .minus(ShirohaSpacing.Sm)
                .minus(ShirohaSpacing.Xxl)
                .minus(ShirohaSpacing.Lg)
                .minus(ShirohaSpacing.Xl)
                .minus(ShirohaSpacing.Xl)
                .minus(12.dp)
                .coerceAtLeast(104.dp)
        }
    } else {
        104.dp
    }
            Column(modifier = Modifier.fillMaxWidth()) {
                val hasRawText = ui.rawText.isNotBlank()
                val hasSelectedFile = ui.selectedFileName != "未选择文件"
                val rawTextTitle = when {
                    ui.useDualImport -> "题目文本"
                    hasRawText || hasSelectedFile -> "原始文本"
                    else -> "题库文本"
                }
                val rawTextHint = when {
                    ui.useDualImport -> "题库文件内容，可在解析前核对调整。"
                    hasRawText || hasSelectedFile -> "可在解析前核对或调整导入文本。"
                    else -> "粘贴题库文本后解析。"
                }
                val rawTextActionButtonWidth = 128.dp
                val rawTextActionButtonHeight = ShirohaDimens.ActionButtonMinHeight
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { ui.importEditorHeaderHeightPx = it.height },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = rawTextTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = rawTextHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    ActionPillButton(
                        icon = Icons.Rounded.PlayArrow,
                        text = "开始解析",
                        primary = true,
                        modifier = Modifier
                            .width(rawTextActionButtonWidth)
                            .height(rawTextActionButtonHeight),
                        fillWidthContent = true,
                        onClick = { actions.startParse() }
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (!ui.rawTextEditorExpanded && ui.rawText.length > LARGE_TEXT_PREVIEW_THRESHOLD) {
                    LargeImportTextPreview(
                        text = ui.rawText,
                        label = "题目文本较长，已收起全文编辑以减少卡顿。",
                        showEditButton = false,
                        onEditFullText = { ui.rawFullEditorMode = true }
                    )
                } else {
                    TextField(
                        value = ui.rawText,
                        onValueChange = {
                            ui.rawText = it
                            ui.rawTextEditorExpanded = it.length <= LARGE_TEXT_PREVIEW_THRESHOLD
                            if (ui.importResult != null || ui.editableQuestions.isNotEmpty() || ui.reviewMode || ui.importedImages.isNotEmpty()) {
                                actions.clearParsedResult(true)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(
                                when {
                                    ui.useDualImport -> 160.dp
                                    hasRawText || hasSelectedFile -> 190.dp
                                    else -> adaptiveInitialEditorHeight
                                }
                            ),
                        enabled = true,
                        minLines = when {
                            ui.useDualImport -> 7
                            hasRawText || hasSelectedFile -> 9
                            else -> 4
                        },
                        shape = RoundedCornerShape(16.dp),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        colors = flatEditorColors(),
                        placeholder = { Text("把标准题库文本粘贴到这里，或通过上方选择文件导入。") }
                    )
                }
                if (hasRawText) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        ActionPillButton(
                            icon = Icons.Rounded.Edit,
                            text = "编辑全文",
                            primary = false,
                            modifier = Modifier
                                .width(rawTextActionButtonWidth)
                                .height(rawTextActionButtonHeight),
                            fillWidthContent = true,
                            onClick = { ui.rawFullEditorMode = true }
                        )
                    }
                }

                if (ui.useDualImport) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "答案文本",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(10.dp))
                    if (!ui.answerTextEditorExpanded && ui.answerText.length > LARGE_TEXT_PREVIEW_THRESHOLD) {
                        LargeImportTextPreview(
                            text = ui.answerText,
                            label = "答案文本较长，已收起全文编辑以减少卡顿。",
                            onEditFullText = { ui.answerFullEditorMode = true }
                        )
                    } else {
                        TextField(
                            value = ui.answerText,
                            onValueChange = {
                                ui.answerText = it
                                ui.answerTextEditorExpanded = it.length <= LARGE_TEXT_PREVIEW_THRESHOLD
                                if (ui.importResult != null || ui.editableQuestions.isNotEmpty() || ui.reviewMode) {
                                    actions.clearParsedResult(false)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            enabled = true,
                            minLines = 7,
                            shape = RoundedCornerShape(16.dp),
                            colors = flatEditorColors(),
                            textStyle = MaterialTheme.typography.bodyMedium,
                            placeholder = { Text("粘贴答案文本，或通过上方按钮选择答案文件。") }
                        )
                    }
                }
            }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImportReviewSummary(ui: ImportUiState) {
    val result = ui.importResult ?: return
    val displayResult = result.copy(questions = ui.editableQuestions)
                NativeImportSummary(
                    result = displayResult,
                    aiSuggestions = ui.aiReviewSuggestions,
                    aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                    aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                    aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds
                )
                val recognizedChapters = remember(ui.importedChapters, ui.editableQuestions) {
                    ui.importedChapters.size + ui.editableQuestions.map { it.importChapterTitle }
                        .filter { it.isNotBlank() }.distinct().size
                }
                if (recognizedChapters > 0) {
                    val unassigned = ui.editableQuestions.count { it.chapterId.isBlank() && it.importChapterTitle.isBlank() }
                    NoticeCard(
                        if (ui.keepImportChapters) "识别 $recognizedChapters 个章节 · $unassigned 题未分章节"
                        else "本次导入的题目将保持未分章节。",
                        warning = false
                    )
                    TextButton(onClick = { ui.keepImportChapters = !ui.keepImportChapters }) {
                        Text(if (ui.keepImportChapters) "本次不分章节" else "保留识别的章节")
                    }
                }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReviewPanel(ui: ImportUiState, actions: ImportActions) {
    val result = ui.importResult ?: return
    val displayResult = result.copy(questions = ui.editableQuestions)
    val warnings = ui.importResult?.warnings.orEmpty()
    val anomalyQuestions = ui.editableQuestions.filter { question ->
        questionMatchesFilter(question, warningsForQuestion(question, warnings), ReviewFilter.ANOMALY)
    }
    val aiSuggestionCount = ui.editableQuestions.count { question ->
        aiSuggestionsForQuestion(question, ui.aiReviewSuggestions).any(::isActionableAiSuggestion)
    }
    val aiApplicableCount = ui.editableQuestions.count { question ->
        aiSuggestionsForQuestion(question, ui.aiReviewSuggestions).any(::canApplyAiSuggestion)
    }
    val missingAnalysisCount = ui.editableQuestions.count(::shouldApplyAiAnalysis)
    val aiAnalysisAppliedCount = ui.editableQuestions.count { it.id in ui.aiAnalysisAppliedQuestionIds.toSet() }
                GlassCard {
                    Text(
                        text = "核对与写入",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "人工核对，可用AI辅助，最后确认保存",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "人工核对",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ActionPillButton(
                            icon = Icons.Rounded.Edit,
                            text = "进入沉浸核对",
                            primary = false,
                            onClick = {
                                if (ui.editableQuestions.isNotEmpty()) {
                                    ui.reviewFilterName = ReviewFilter.ALL.name
                                    ui.reviewIndex = ui.reviewIndex.coerceIn(0, ui.editableQuestions.lastIndex)
                                    ui.reviewMode = true
                                }
                            }
                        )
                        ActionPillButton(
                            icon = Icons.Rounded.CheckCircle,
                            text = if (ui.previewOnlyAnomaly) "显示全部题" else "仅看异常题",
                            primary = ui.previewOnlyAnomaly,
                            onClick = {
                                val nextOnlyAnomaly = !ui.previewOnlyAnomaly
                                ui.previewOnlyAnomaly = nextOnlyAnomaly
                                ui.statusText = if (nextOnlyAnomaly) {
                                    "快速预览已切换为仅显示异常题，共 ${anomalyQuestions.size} 题。"
                                } else {
                                    "快速预览已切换为全部题目。"
                                }
                                ui.isStatusWarn = false
                            }
                        )
                        ActionPillButton(
                            icon = Icons.Rounded.Description,
                            text = "看缺解析 $missingAnalysisCount",
                            primary = false,
                            enabled = missingAnalysisCount > 0,
                            onClick = {
                                ui.reviewFilterName = ReviewFilter.MISSING_ANALYSIS.name
                                firstMatchingQuestionIndex(
                                    questions = ui.editableQuestions,
                                    warnings = warnings,
                                    aiSuggestions = ui.aiReviewSuggestions,
                                    aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                                    aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                                    aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds,
                                    filter = ReviewFilter.MISSING_ANALYSIS
                                )?.let { ui.reviewIndex = it }
                                ui.reviewMode = true
                            }
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "AI 辅助",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                        ActionPillButton(
                            icon = Icons.Rounded.AutoAwesome,
                            text = "AI重构",
                            primary = QuizRepository.isAiConfigured() && QuizRepository.aiRefactorEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .alpha(if (QuizRepository.isAiConfigured() && QuizRepository.aiRefactorEnabled) 1f else ShirohaDimens.DisabledAlpha),
                            fillWidthContent = true,
                            enabled = ui.editableQuestions.isNotEmpty() && ui.rawText.isNotBlank() && !ui.isImportBusy,
                            onClick = {
                                if (!QuizRepository.isAiConfigured()) {
                                    ui.showAiConfigPrompt = true
                                    ui.statusText = "AI 重构：请先在个人偏好 → AI 设置中配置接口。"
                                    ui.isStatusWarn = true
                                    return@ActionPillButton
                                }
                                if (!QuizRepository.aiRefactorEnabled) {
                                    ui.statusText = "AI 重构未启用，请先在个人偏好 → AI 设置中开启。"
                                    ui.isStatusWarn = true
                                    return@ActionPillButton
                                }
                                val sourceText = ui.rawText.trim()
                                val answerSourceText = ui.answerText.trim()
                                if (sourceText.isBlank()) {
                                    ui.statusText = "AI 重构需要原始文本，请先导入或粘贴题库文本。"
                                    ui.isStatusWarn = true
                                    return@ActionPillButton
                                }
                                val sourceLength = sourceText.length + answerSourceText.length
                                if (sourceLength > QuizRepository.aiRefactorMaxChars) {
                                    ui.statusText = "AI 重构：原文约 ${sourceLength} 字，超过当前上限 ${QuizRepository.aiRefactorMaxChars} 字。请在 AI 设置中调大上限，或拆分题库后处理。"
                                    ui.isStatusWarn = true
                                    return@ActionPillButton
                                }
                                val warningTexts = displayResult.warnings.map { warning ->
                                    val numberText = warning.questionNumber?.takeIf { it.isNotBlank() }?.let { "题号$it：" }.orEmpty()
                                    "${warning.level.name}：$numberText${warning.message}"
                                }.distinct().take(120)
                                val beforeCount = ui.editableQuestions.size
                                ui.aiBatchState = null
                                ui.statusText = "AI 重构中：优先生成结构化题目 JSON；结构化校验失败时自动退回标准文本重解析。"
                                ui.isStatusWarn = false
                                actions.scope.launch {
                                    ui.isImportBusy = true
                                    ui.busyText = "AI 重构中……"
                                    runCatching {
                                        withContext(Dispatchers.IO) {
                                            val refactorResult = ShirohaAiClient.refactorQuestions(
                                                apiBaseUrl = QuizRepository.aiApiBaseUrl,
                                                apiKey = QuizRepository.aiApiKey,
                                                modelName = QuizRepository.aiModelName,
                                                rawText = sourceText,
                                                answerText = answerSourceText,
                                                currentQuestions = ui.editableQuestions,
                                                warnings = warningTexts,
                                                timeoutSeconds = QuizRepository.aiTimeoutSeconds
                                            )
                                            val cleanedText = refactorResult.cleanedText.orEmpty().trim()
                                            val cleanedAnswerText = refactorResult.cleanedAnswerText.orEmpty().trim()
                                            val reparsedResult = if (cleanedText.isNotBlank()) {
                                                val parsed = if (cleanedAnswerText.isNotBlank()) {
                                                    QuizImportParser.parseDualText(cleanedText, cleanedAnswerText)
                                                } else {
                                                    QuizImportParser.parseStandardText(cleanedText)
                                                }
                                                if (ui.importedImages.isNotEmpty()) {
                                                    QuestionImageBinder.attach(parsed, ui.importedImages)
                                                } else {
                                                    parsed
                                                }
                                            } else {
                                                null
                                            }
                                            AiRefactorApplyResult(refactorResult = refactorResult, reparsedResult = reparsedResult)
                                        }
                                    }.onSuccess { applyResult ->
                                        val refactorResult = applyResult.refactorResult
                                        val reparsedResult = applyResult.reparsedResult
                                        val directQuestions = refactorResult.questions
                                        val refactorNotes = (
                                            refactorResult.notes +
                                                refactorResult.structuredValidationIssues.map { "结构化校验：$it" }
                                            ).distinct()

                                        if (refactorResult.structuredUsable && directQuestions.isNotEmpty()) {
                                            val countNote = if (beforeCount > 0 && directQuestions.size != beforeCount) {
                                                listOf("结构化重构题数由 $beforeCount 题变为 ${directQuestions.size} 题，请重点核对是否存在合并、漏题或原解析碎片。")
                                            } else {
                                                emptyList()
                                            }
                                            val directBaseResult = displayResult.copy(
                                                questions = directQuestions,
                                                strategyName = "${displayResult.strategyName} + AI结构化重构",
                                                warnings = emptyList(),
                                                diagnostics = displayResult.diagnostics.copy(
                                                    blockCount = directQuestions.size,
                                                    answeredCount = directQuestions.count { it.answer.isNotEmpty() || it.blankAnswers.any { group -> group.isNotEmpty() } },
                                                    candidateCount = directQuestions.size,
                                                    notes = (
                                                        displayResult.diagnostics.notes +
                                                            "AI重构：优先采用结构化 JSON，由 $beforeCount 题重整为 ${directQuestions.size} 题。" +
                                                            refactorNotes +
                                                            countNote
                                                        ).distinct()
                                                )
                                            )
                                            val directBoundResult = if (ui.importedImages.isNotEmpty()) {
                                                QuestionImageBinder.attach(directBaseResult, ui.importedImages)
                                            } else {
                                                directBaseResult
                                            }
                                            val refactoredQuestions = directBoundResult.questions
                                            val nextWarnings = refreshImportWarningsForQuestions(
                                                aiRefactorImportWarnings(
                                                    refactorNotes + countNote,
                                                    "AI重构已采用结构化题目 JSON，并通过基础结构校验。请人工确认题量、题干、选项、答案和解析后再保存。"
                                                ) + directBoundResult.warnings,
                                                refactoredQuestions
                                            )
                                            val nextResult = directBoundResult.copy(
                                                warnings = nextWarnings
                                            )
                                            ui.importResult = nextResult
                                            ui.editableQuestions = refactoredQuestions
                                            ui.reviewIndex = 0
                                            ui.reviewFilterName = ReviewFilter.ALL.name
                                            ui.previewOnlyAnomaly = false
                                            ui.aiReviewedQuestionIds = emptyList()
                                            ui.aiAnalyzedQuestionIds = emptyList()
                                            ui.aiAnalysisAppliedQuestionIds = emptyList()
                                            ui.aiReviewSuggestions = emptyList()
                                            ui.statusText = "AI 重构完成：已采用结构化 JSON，由 $beforeCount 题得到 ${refactoredQuestions.size} 题；未再次经过题块切割。请先人工核对，再继续 AI 核对或 AI 补解析。"
                                            ui.isStatusWarn = nextWarnings.isNotEmpty()
                                        } else if (reparsedResult != null && reparsedResult.questions.isNotEmpty()) {
                                            val refactoredQuestions = reparsedResult.questions
                                            val fallbackLabel = if (refactorResult.usedCleanTextFallback) {
                                                "结构化 JSON 校验失败后已自动使用 clean_text 兜底，并重新本地解析。"
                                            } else {
                                                "AI 返回 clean_text，已重新本地解析。"
                                            }
                                            val nextWarnings = refreshImportWarningsForQuestions(
                                                aiRefactorImportWarnings(
                                                    refactorNotes,
                                                    "$fallbackLabel 请人工确认题量、题干、选项、答案和解析后再保存。"
                                                ) + reparsedResult.warnings,
                                                refactoredQuestions
                                            )
                                            val nextResult = reparsedResult.copy(
                                                strategyName = "AI文本兜底重解析 + ${reparsedResult.strategyName}",
                                                warnings = nextWarnings,
                                                diagnostics = reparsedResult.diagnostics.copy(
                                                    notes = (
                                                        reparsedResult.diagnostics.notes +
                                                            "AI重构：结构化结果未直接采用，已走 clean_text 兜底，由 $beforeCount 题解析为 ${refactoredQuestions.size} 题。" +
                                                            refactorNotes
                                                        ).distinct()
                                                )
                                            )
                                            ui.importResult = nextResult
                                            ui.editableQuestions = refactoredQuestions
                                            ui.reviewIndex = 0
                                            ui.reviewFilterName = ReviewFilter.ALL.name
                                            ui.previewOnlyAnomaly = false
                                            ui.aiReviewedQuestionIds = emptyList()
                                            ui.aiAnalyzedQuestionIds = emptyList()
                                            ui.aiAnalysisAppliedQuestionIds = emptyList()
                                            ui.aiReviewSuggestions = emptyList()
                                            ui.statusText = "AI 重构完成：结构化结果不可直接采用，已自动退回标准文本重解析，由 $beforeCount 题得到 ${refactoredQuestions.size} 题。请先人工核对。"
                                            ui.isStatusWarn = true
                                        } else if (reparsedResult != null) {
                                            ui.statusText = "AI 重构已退回标准文本，但本地重解析仍未得到可用题目，当前待核对结果未改动。"
                                            ui.isStatusWarn = true
                                        } else {
                                            ui.statusText = "AI 重构没有得到通过校验的结构化题目或可用文本兜底，当前待核对结果未改动。"
                                            ui.isStatusWarn = true
                                        }
                                    }.onFailure { error ->
                                        ui.statusText = "AI 重构失败：${error.message ?: "请检查接口配置"}"
                                        ui.isStatusWarn = true
                                    }
                                    ui.isImportBusy = false
                                    ui.busyText = ""
                                }
                            }
                        )
                        ActionPillButton(
                            icon = Icons.Rounded.AutoAwesome,
                            text = "AI核对",
                            primary = QuizRepository.isAiConfigured() && QuizRepository.aiReviewEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .alpha(if (QuizRepository.isAiConfigured() && QuizRepository.aiReviewEnabled) 1f else ShirohaDimens.DisabledAlpha),
                            fillWidthContent = true,
                            enabled = ui.editableQuestions.isNotEmpty() && !ui.isImportBusy,
                            onClick = { actions.openAiTaskSheet(AiImportTaskMode.REVIEW) }
                        )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                        ActionPillButton(
                            icon = Icons.Rounded.AutoAwesome,
                            text = "AI补解析",
                            primary = QuizRepository.isAiConfigured() && QuizRepository.aiAnalysisEnabled,
                            modifier = Modifier
                                .weight(1f)
                                .alpha(if (QuizRepository.isAiConfigured() && QuizRepository.aiAnalysisEnabled) 1f else ShirohaDimens.DisabledAlpha),
                            fillWidthContent = true,
                            enabled = ui.editableQuestions.isNotEmpty() && !ui.isImportBusy,
                            onClick = { actions.openAiTaskSheet(AiImportTaskMode.ANALYSIS) }
                        )

                        ActionPillButton(
                            icon = Icons.Rounded.CheckCircle,
                            text = "看AI建议 $aiSuggestionCount",
                            primary = aiSuggestionCount > 0,
                            modifier = Modifier.weight(1f),
                            fillWidthContent = true,
                            enabled = aiSuggestionCount > 0,
                            onClick = {
                                ui.reviewFilterName = ReviewFilter.AI_SUGGESTION.name
                                firstMatchingQuestionIndex(
                                    questions = ui.editableQuestions,
                                    warnings = warnings,
                                    aiSuggestions = ui.aiReviewSuggestions,
                                    aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                                    aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                                    aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds,
                                    filter = ReviewFilter.AI_SUGGESTION
                                )?.let { ui.reviewIndex = it }
                                ui.reviewMode = true
                            }
                        )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                        ActionPillButton(
                            icon = Icons.Rounded.CheckCircle,
                            text = "看可采纳 $aiApplicableCount",
                            primary = aiApplicableCount > 0,
                            enabled = aiApplicableCount > 0,
                            onClick = {
                                ui.reviewFilterName = ReviewFilter.AI_APPLICABLE.name
                                firstMatchingQuestionIndex(
                                    questions = ui.editableQuestions,
                                    warnings = warnings,
                                    aiSuggestions = ui.aiReviewSuggestions,
                                    aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                                    aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                                    aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds,
                                    filter = ReviewFilter.AI_APPLICABLE
                                )?.let { ui.reviewIndex = it }
                                ui.reviewMode = true
                            }
                        )
                        ActionPillButton(
                            icon = Icons.Rounded.Description,
                            text = "看AI补解析 $aiAnalysisAppliedCount",
                            primary = aiAnalysisAppliedCount > 0,
                            enabled = aiAnalysisAppliedCount > 0,
                            onClick = {
                                ui.reviewFilterName = ReviewFilter.AI_ANALYZED.name
                                firstMatchingQuestionIndex(
                                    questions = ui.editableQuestions,
                                    warnings = warnings,
                                    aiSuggestions = ui.aiReviewSuggestions,
                                    aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                                    aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                                    aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds,
                                    filter = ReviewFilter.AI_ANALYZED
                                )?.let { ui.reviewIndex = it }
                                ui.reviewMode = true
                            }
                        )
                        }
                    }
                    ui.aiBatchState?.let { state ->
                        Spacer(Modifier.height(10.dp))
                        AiImportBatchProgressCard(
                            state = state,
                            onStop = {
                                ui.aiStopRequested = true
                                ui.aiBatchState = ui.aiBatchState?.copy(
                                    status = AiImportBatchStatus.STOPPING,
                                    message = "当前批次完成后停止，不再发送下一批。"
                                )
                            },
                            onContinue = {
                                if (state.status == AiImportBatchStatus.COMPLETED) {
                                    actions.openAiTaskSheet(state.mode)
                                } else {
                                    actions.continueAiBatch(state)
                                }
                            }
                        )
                    }
                    val aiStatusText = ui.statusText.takeIf {
                        ui.aiBatchState == null && shouldShowAiStatusInImport(it)
                    }
                    if (aiStatusText != null) {
                        Spacer(Modifier.height(10.dp))
                        NoticeCard(aiStatusText, warning = ui.isStatusWarn)
                    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImportActionsSection(ui: ImportUiState, actions: ImportActions) {
    val questionsToSave = if (ui.keepImportChapters) ui.editableQuestions else ui.editableQuestions.map {
        it.copy(chapterId = "", importChapterTitle = "")
    }
    val chaptersToSave = if (ui.keepImportChapters) ui.importedChapters else emptyList()

    GlassCard {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "确认写入",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ActionPillButton(
                            icon = Icons.Rounded.Save,
                            text = "新建题库",
                            primary = ui.saveMode == ImportSaveMode.NEW_BANK.name,
                            modifier = Modifier.weight(1f),
                            fillWidthContent = true,
                            onClick = { ui.saveMode = ImportSaveMode.NEW_BANK.name }
                        )
                        ActionPillButton(
                            icon = Icons.Rounded.Add,
                            text = "追加题目",
                            primary = ui.saveMode == ImportSaveMode.APPEND_TO_BANK.name,
                            modifier = Modifier.weight(1f),
                            fillWidthContent = true,
                            onClick = {
                                ui.saveMode = ImportSaveMode.APPEND_TO_BANK.name
                                if (ui.appendTargetBankId == null) {
                                    ui.appendTargetBankId = QuizRepository.activeBank()?.id ?: QuizRepository.banks.firstOrNull()?.id
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (ui.saveMode == ImportSaveMode.NEW_BANK.name) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = ui.newBankName,
                                onValueChange = { ui.newBankName = it },
                                label = { Text("二级题库名") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            val bankGroups = QuizRepository.banks.map { it.groupName.trim() }
                            val isNewGroup = ui.newBankGroupName != DEFAULT_BANK_GROUP_NAME && ui.newBankGroupName !in bankGroups
                            SelectionField("一级分组", ui.newBankGroupName, detail = "新分组".takeIf { isNewGroup }) {
                                ui.showNewBankGroupPicker = true
                            }
                            if (ui.showNewBankGroupPicker) {
                                ImportGroupPicker(
                                    currentGroup = ui.newBankGroupName,
                                    bankGroups = bankGroups,
                                    onDismiss = { ui.showNewBankGroupPicker = false },
                                    onApply = { group ->
                                        ui.newBankGroupName = group
                                        ui.showNewBankGroupPicker = false
                                    }
                                )
                            }
                            ActionPillButton(
                                icon = Icons.Rounded.Save,
                                text = "保存新题库",
                                primary = true,
                                onClick = {
                                    val cleanGroupName = ui.newBankGroupName.trim().ifBlank { DEFAULT_BANK_GROUP_NAME }
                                    val bankName = ui.newBankName.trim().ifBlank { defaultImportBankName(ui.selectedFileName) }
                                    QuizRepository.importBank(actions.context, bankName, questionsToSave, cleanGroupName, chaptersToSave)
                                    ui.statusText = "已新建题库：$cleanGroupName / $bankName，共 ${ui.editableQuestions.size} 题。"
                                    ui.isStatusWarn = false
                                    if (ui.ocrImportActive) DocumentRecognitionManager.onQuestionBankImportSaved()
                                    actions.onImportSaved()
                                }
                            )
                        }
                    } else {
                        val appendTargetBank = QuizRepository.banks.firstOrNull { it.id == ui.appendTargetBankId }
                            ?: QuizRepository.activeBank()
                            ?: QuizRepository.banks.firstOrNull()
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            NoticeCard("追加导入会保留旧题并添加新题；本版不会自动去重，也不会替换原题库。", warning = false)
                            if (QuizRepository.banks.isEmpty()) {
                                NoticeCard("当前没有可追加的旧题库，请先保存为新题库。", warning = true)
                            } else {
                                Text(
                                    text = "选择目标题库",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    QuizRepository.banks.forEach { bank ->
                                        val selected = bank.id == appendTargetBank?.id
                                        ActionPillButton(
                                            icon = Icons.Rounded.Done,
                                            text = bankDisplayPath(bank.groupName, bank.name),
                                            primary = selected,
                                            onClick = { ui.appendTargetBankId = bank.id }
                                        )
                                    }
                                }
                                ActionPillButton(
                                    icon = Icons.Rounded.Add,
                                    text = "追加到选中题库",
                                    primary = true,
                                    enabled = appendTargetBank != null,
                                    onClick = {
                                        val target = appendTargetBank ?: return@ActionPillButton
                                        val oldCount = target.questions.size
                                        val success = QuizRepository.appendQuestionsToBank(actions.context, target.id, questionsToSave, chaptersToSave)
                                        ui.statusText = if (success) {
                                            "已追加到：${bankDisplayPath(target.groupName, target.name)}，新增 ${ui.editableQuestions.size} 题，当前共 ${oldCount + ui.editableQuestions.size} 题。"
                                        } else {
                                            "追加失败：没有找到目标题库。"
                                        }
                                        ui.isStatusWarn = !success
                                        if (success) {
                                            if (ui.ocrImportActive) DocumentRecognitionManager.onQuestionBankImportSaved()
                                            actions.onImportSaved()
                                        }
                                    }
                                )
                            }
                        }
                    }
    }
}

@Composable
internal fun ImportPreviewSection(ui: ImportUiState) {
    val warnings = ui.importResult?.warnings.orEmpty()
    val anomalyQuestions = ui.editableQuestions.filter { question ->
        questionMatchesFilter(question, warningsForQuestion(question, warnings), ReviewFilter.ANOMALY)
    }
    val previewQuestions = if (ui.previewOnlyAnomaly) anomalyQuestions else ui.editableQuestions
                NativeImportPreview(
                    questions = previewQuestions,
                    totalQuestionCount = ui.editableQuestions.size,
                    onlyShowAnomaly = ui.previewOnlyAnomaly,
                    aiSuggestions = ui.aiReviewSuggestions,
                    aiReviewedQuestionIds = ui.aiReviewedQuestionIds,
                    aiAnalyzedQuestionIds = ui.aiAnalyzedQuestionIds,
                    aiAnalysisAppliedQuestionIds = ui.aiAnalysisAppliedQuestionIds
                )
}
