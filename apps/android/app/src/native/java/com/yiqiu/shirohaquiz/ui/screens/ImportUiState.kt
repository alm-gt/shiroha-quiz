// Round 12.2：ImportScreen 的状态持有者。
// 之前几十个 remember { mutableStateOf(...) } 都堆在 ImportScreen 本体里，
// 超大 Composable 方法在 ART 上会被 verifier 拒绝（VerifyError），
// 因此收拢到这里，让每个分区只通过参数读取自己需要的状态。
package com.yiqiu.shirohaquiz.ui.screens

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yiqiu.shirohaquiz.ai.AiReviewSuggestion
import com.yiqiu.shirohaquiz.core.anki.AnkiDeckPreview
import com.yiqiu.shirohaquiz.importer.model.ImportResult
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.state.BankChapter
import com.yiqiu.shirohaquiz.state.DEFAULT_BANK_GROUP_NAME
import java.io.File

@Stable
internal class ImportUiState(private val draft: ImportSourceDraft) {

    // 来自工作区草稿，跨页面共享
    var rawText by draft.rawText
    var answerText by draft.answerText
    var selectedFileName by draft.selectedFileName
    var selectedAnswerFileName by draft.selectedAnswerFileName
    var useDualImport by draft.useDualImport
    var importedImages by draft.importedImages
    var importedImageAssignments by draft.importedImageAssignments
    var ocrImportActive by draft.ocrImportActive

    // 解析结果与核对状态
    var importResult by mutableStateOf<ImportResult?>(null)
    var editableQuestions by mutableStateOf<List<Question>>(emptyList())
    var importedChapters by mutableStateOf<List<BankChapter>>(emptyList())
    var keepImportChapters by mutableStateOf(true)
    var reviewMode by mutableStateOf(false)
    var reviewIndex by mutableStateOf(0)
    var reviewEditingIndex by mutableStateOf<Int?>(null)
    var reviewEditFromFilterList by mutableStateOf(false)
    var reviewFilterListFocusTick by mutableStateOf(0)
    var reviewFilterName by mutableStateOf(ReviewFilter.ALL.name)

    // 状态提示
    var statusText by mutableStateOf("")
    var isStatusWarn by mutableStateOf(false)
    var isImportBusy by mutableStateOf(false)
    var busyText by mutableStateOf("")

    // 编辑区
    var importTab by mutableIntStateOf(0)
    var rawTextEditorExpanded by mutableStateOf(true)
    var answerTextEditorExpanded by mutableStateOf(true)
    var rawFullEditorMode by mutableStateOf(false)
    var answerFullEditorMode by mutableStateOf(false)
    var previewOnlyAnomaly by mutableStateOf(false)

    // AI 辅助
    var showAiConfigPrompt by mutableStateOf(false)
    var aiReviewedQuestionIds by mutableStateOf<List<String>>(emptyList())
    var aiAnalyzedQuestionIds by mutableStateOf<List<String>>(emptyList())
    var aiAnalysisAppliedQuestionIds by mutableStateOf<List<String>>(emptyList())
    var aiReviewSuggestions by mutableStateOf<List<AiReviewSuggestion>>(emptyList())
    var aiTaskSheetModeName by mutableStateOf<String?>(null)
    var aiTaskScopeName by mutableStateOf(AiImportScope.CURRENT_FILTER.name)
    var aiTaskTotalChoice by mutableIntStateOf(20)
    var aiTaskCustomTotal by mutableIntStateOf(20)
    var aiTaskRangeStart by mutableIntStateOf(1)
    var aiTaskRangeEnd by mutableIntStateOf(1)
    var aiTaskSkipProcessed by mutableStateOf(true)
    var showAiCustomTotalDialog by mutableStateOf(false)
    var showAiCustomRangeDialog by mutableStateOf(false)
    var aiCustomTotalInput by mutableStateOf("")
    var aiRangeStartInput by mutableStateOf("")
    var aiRangeEndInput by mutableStateOf("")
    var aiDialogError by mutableStateOf<String?>(null)
    var aiBatchState by mutableStateOf<AiImportBatchState?>(null)
    var aiStopRequested by mutableStateOf(false)

    // 保存题库
    var saveMode by mutableStateOf(ImportSaveMode.NEW_BANK.name)
    var newBankGroupName by mutableStateOf(DEFAULT_BANK_GROUP_NAME)
    var showNewBankGroupPicker by mutableStateOf(false)
    var newBankName by mutableStateOf("导入题库")
    var appendTargetBankId by mutableStateOf<String?>(null)

    // Anki 导入
    var ankiPreview by mutableStateOf<AnkiDeckPreview?>(null)
    var ankiPickedFile by mutableStateOf<File?>(null)

    // 自适应编辑器高度
    var importViewportHeightPx by mutableIntStateOf(0)
    var importTopContentHeightPx by mutableIntStateOf(0)
    var importEditorHeaderHeightPx by mutableIntStateOf(0)
}
