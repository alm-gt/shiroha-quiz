// Round 12.2：ImportScreen 的动作集合。
// 分区 Composable 只持有 ImportUiState + ImportActions 两个参数，
// 不再各自声明几十个回调参数，也避免把动作实现塞回布局方法里。
package com.yiqiu.shirohaquiz.ui.screens

import android.content.Context
import androidx.compose.runtime.Stable
import com.yiqiu.shirohaquiz.importer.model.ImportResult
import com.yiqiu.shirohaquiz.importer.model.ImportWarning
import com.yiqiu.shirohaquiz.importer.model.Question
import kotlinx.coroutines.CoroutineScope

@Stable
internal class ImportActions {
    lateinit var context: Context
    lateinit var scope: CoroutineScope

    var pickBankFile: () -> Unit = {}
    var pickAnswerFile: () -> Unit = {}
    var pickAnki: () -> Unit = {}

    var clearParsedResult: (Boolean) -> Unit = {}
    var applyParsedResult: (ImportResult) -> Unit = {}
    var syncEditableQuestions: (List<Question>) -> Unit = {}
    var syncEditableQuestionsWithWarnings: (List<Question>, List<ImportWarning>) -> Unit =
        { _, _ -> }
    var openAiTaskSheet: (AiImportTaskMode) -> Unit = {}
    var launchAiBatch: (AiImportTaskMode, List<Question>, String, AiImportBatchState?) -> Unit =
        { _, _, _, _ -> }
    var continueAiBatch: (AiImportBatchState) -> Unit = {}
    var startParse: () -> Unit = {}
    var deleteReviewQuestionAt: (Int) -> Unit = {}

    var onImportSaved: () -> Unit = {}
    var onOpenPreference: () -> Unit = {}
    var onOpenDocumentRecognition: () -> Unit = {}
}
