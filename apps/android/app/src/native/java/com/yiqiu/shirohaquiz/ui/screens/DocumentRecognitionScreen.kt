package com.yiqiu.shirohaquiz.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.document.DocumentImportTarget
import com.yiqiu.shirohaquiz.document.DocumentRecognitionManager
import com.yiqiu.shirohaquiz.document.MinerUMode
import com.yiqiu.shirohaquiz.document.MinerUModelVersion
import com.yiqiu.shirohaquiz.document.MinerUSettings
import com.yiqiu.shirohaquiz.document.OcrExportFormat
import com.yiqiu.shirohaquiz.document.OcrBatchTask
import com.yiqiu.shirohaquiz.document.OcrFileSupport
import com.yiqiu.shirohaquiz.document.OcrTaskStatus
import com.yiqiu.shirohaquiz.ui.components.ActionPillButton
import com.yiqiu.shirohaquiz.ui.components.GlassCard
import com.yiqiu.shirohaquiz.ui.components.NoticeCard
import com.yiqiu.shirohaquiz.ui.components.StatusChip
import com.yiqiu.shirohaquiz.ui.components.shirohaNoRippleClickable
import com.yiqiu.shirohaquiz.ui.theme.ShirohaColors
import com.yiqiu.shirohaquiz.ui.theme.ShirohaDimens
import com.yiqiu.shirohaquiz.ui.theme.ShirohaRadius
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing
import kotlinx.coroutines.launch

/**
 * 文档识别页（Round 12 重构）。
 *
 * 结构上做了两件事：
 * 1. 顶部补上标准 `TopAppBar` + 返回箭头，系统返回也由 `BackHandler` 吃掉——
 *    之前只有一个「返回」胶囊按钮，从边缘侧滑仍会把整个 App 退掉；
 * 2. 单文件识别升级为**待识别文件队列**：多选文件、串行识别、单项重试、落盘工作区。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentRecognitionScreen(
    onBack: () -> Unit,
    onUseResultForImport: () -> Unit
) {
    val settings = DocumentRecognitionManager.settings
    val tasks = DocumentRecognitionManager.batchTasks
    val running = DocumentRecognitionManager.batchRunning
    val saving = DocumentRecognitionManager.batchSaving
    val message = DocumentRecognitionManager.uiMessage
    val scope = rememberCoroutineScope()

    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var showPrivacyDialog by rememberSaveable { mutableStateOf(false) }
    var showLeaveDialog by rememberSaveable { mutableStateOf(false) }
    var showMergeConfirm by rememberSaveable { mutableStateOf(false) }
    var tokenDraft by remember { mutableStateOf("") }
    var tokenVisible by rememberSaveable { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) DocumentRecognitionManager.addDocuments(uris)
    }

    fun leave() {
        if (running) showLeaveDialog = true else onBack()
    }

    BackHandler(enabled = true) { leave() }

    val pendingCount = tasks.count { it.status == OcrTaskStatus.PENDING }
    val finishedCount = tasks.count { it.isFinished }
    val successCount = tasks.count { it.status == OcrTaskStatus.SUCCESS }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("文档识别") },
                navigationIcon = {
                    IconButton(onClick = ::leave) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(
                    start = ShirohaSpacing.Xl,
                    top = ShirohaSpacing.Sm,
                    end = ShirohaSpacing.Xl,
                    bottom = ShirohaSpacing.Xxl
                ),
            verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
        ) {
            Text(
                text = "使用 MinerU 在线解析文档，核对文本后可保存到工作区或进入题库导入。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            message?.let {
                NoticeCard(
                    text = it,
                    warning = it.contains("失败") || it.contains("无法") ||
                        it.contains("超过") || it.contains("无效") || it.contains("不支持")
                )
            }

            OcrQueueCard(
                tasks = tasks,
                running = running,
                onAdd = {
                    DocumentRecognitionManager.clearUiMessage()
                    filePicker.launch(OcrFileSupport.MIME_TYPES)
                },
                onStart = { showPrivacyDialog = true },
                onCancel = DocumentRecognitionManager::cancelBatch,
                onClearFinished = {
                    DocumentRecognitionManager.clearFinishedBatchTasks()
                    selectedId = null
                },
                onRetry = DocumentRecognitionManager::retryBatchTask,
                onRemove = { id ->
                    DocumentRecognitionManager.removeBatchTask(id)
                    if (selectedId == id) selectedId = null
                },
                onSelect = { id -> selectedId = if (selectedId == id) null else id }
            )

            if (finishedCount > 0) {
                Text(
                    text = "总进度：已完成 $finishedCount / ${tasks.size} · 成功 $successCount",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val selected = tasks.firstOrNull { it.id == selectedId }
            if (selected != null && selected.status == OcrTaskStatus.SUCCESS) {
                OcrResultPreviewCard(
                    task = selected,
                    enabled = !running && !saving,
                    onSave = {
                        scope.launch { DocumentRecognitionManager.saveAllBatchResults() }
                    },
                    onUseForImport = {
                        scope.launch {
                            if (DocumentRecognitionManager.prepareImportDraftFromBatch(selected.id)) {
                                onUseResultForImport()
                            }
                        }
                    }
                )
            }

            RecognitionSettingsCard(
                settings = settings,
                enabled = !running,
                preciseTokenConfigured = DocumentRecognitionManager.preciseTokenConfigured,
                tokenDraft = tokenDraft,
                tokenVisible = tokenVisible,
                showAdvanced = showAdvanced,
                onSettingsChange = DocumentRecognitionManager::updateSettings,
                onTokenDraftChange = { tokenDraft = it.take(4_096) },
                onTokenVisibilityChange = { tokenVisible = !tokenVisible },
                onSaveToken = {
                    if (DocumentRecognitionManager.savePreciseToken(tokenDraft)) tokenDraft = ""
                },
                onClearToken = {
                    DocumentRecognitionManager.clearPreciseToken()
                    tokenDraft = ""
                },
                onToggleAdvanced = { showAdvanced = !showAdvanced }
            )

            if (successCount > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ActionPillButton(
                        icon = Icons.Rounded.Save,
                        text = "全部保存到工作区",
                        primary = true,
                        enabled = !running && !saving,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        onClick = {
                            scope.launch { DocumentRecognitionManager.saveAllBatchResults() }
                        }
                    )
                    ActionPillButton(
                        icon = Icons.Rounded.Save,
                        text = "合并保存",
                        primary = false,
                        enabled = !running && !saving,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        onClick = { showMergeConfirm = true }
                    )
                }
                Text(
                    text = "推荐逐文件保存：单个文件失败不会污染整批结果。保存后由 Inbox 在下次扫描时自动导入。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            NoticeCard(
                text = "隐私提示：所选文件会上传至 MinerU 服务器处理。请勿上传含敏感、涉密或无权处理的文档。" +
                    "Token 仅加密保存在本机，不进入题库备份。识别结果不会自动写入题库。",
                warning = false
            )
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("确认上传 ${pendingCount} 个文件？") },
            text = {
                Text(
                    "文件将逐个上传至 MinerU 在线解析，识别结果只进入本地队列，" +
                        "不会自动创建或覆盖题库。长任务期间请不要锁屏或切到后台。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showPrivacyDialog = false
                    DocumentRecognitionManager.startBatch()
                }) { Text("同意并开始") }
            },
            dismissButton = { TextButton(onClick = { showPrivacyDialog = false }) { Text("取消") } }
        )
    }

    if (showMergeConfirm) {
        AlertDialog(
            onDismissRequest = { showMergeConfirm = false },
            title = { Text("合并保存？") },
            text = { Text("所有成功结果会合成一套文件（md / docx / 图片）写入工作区 ocr/ 的同一个目录。若其中一份内容有问题，整份文件都会受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    showMergeConfirm = false
                    scope.launch { DocumentRecognitionManager.saveMergedBatchResults() }
                }) { Text("仍然合并") }
            },
            dismissButton = { TextButton(onClick = { showMergeConfirm = false }) { Text("取消") } }
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("识别还在进行") },
            text = { Text("离开后队列会暂停，未完成项可在回到本页后重新提交。") },
            confirmButton = {
                TextButton(onClick = {
                    showLeaveDialog = false
                    onBack()
                }) { Text("仍然离开") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showLeaveDialog = false
                }) { Text("留在此页") }
            }
        )
    }
}

@Composable
private fun OcrQueueCard(
    tasks: List<OcrBatchTask>,
    running: Boolean,
    onAdd: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onClearFinished: () -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
    onSelect: (String) -> Unit
) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("待识别文件队列", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "支持 PDF、Word、PPT、Excel、CSV、图片等格式",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (tasks.isEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "还没有文件。可一次选择多个文件，队列会逐个串行识别，单个失败不影响其它文件。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        tasks.forEach { task ->
            OcrTaskRow(
                task = task,
                enabled = !running,
                onRetry = { onRetry(task.id) },
                onRemove = { onRemove(task.id) },
                onSelect = { onSelect(task.id) }
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ActionPillButton(
                icon = Icons.Rounded.Add,
                text = "添加文件",
                primary = false,
                enabled = !running,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp),
                onClick = onAdd
            )
            if (running) {
                ActionPillButton(
                    icon = Icons.Rounded.Stop,
                    text = "取消队列",
                    primary = false,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    onClick = onCancel
                )
            } else {
                ActionPillButton(
                    icon = Icons.Rounded.PlayArrow,
                    text = "开始识别",
                    primary = true,
                    enabled = tasks.any { it.status == OcrTaskStatus.PENDING },
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp),
                    onClick = onStart
                )
            }
        }
        if (tasks.any { it.isFinished } && !running) {
            TextButton(onClick = onClearFinished, modifier = Modifier.align(Alignment.End)) {
                Text("清理已结束项")
            }
        }
    }
}

@Composable
private fun OcrTaskRow(
    task: OcrBatchTask,
    enabled: Boolean,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    onSelect: () -> Unit
) {
    val statusText = when (task.status) {
        OcrTaskStatus.PENDING -> "等待中"
        OcrTaskStatus.UPLOADING -> "上传中"
        OcrTaskStatus.PARSING -> "解析中"
        OcrTaskStatus.SUCCESS -> "已完成"
        OcrTaskStatus.FAILED -> "失败"
        OcrTaskStatus.CANCELLED -> "已取消"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shirohaNoRippleClickable(enabled = task.status == OcrTaskStatus.SUCCESS) { onSelect() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = when (task.status) {
                OcrTaskStatus.SUCCESS -> Icons.Rounded.CheckCircle
                OcrTaskStatus.FAILED -> Icons.Rounded.ErrorOutline
                else -> Icons.Rounded.Description
            },
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = when (task.status) {
                OcrTaskStatus.SUCCESS -> MaterialTheme.colorScheme.primary
                OcrTaskStatus.FAILED -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.fileName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = formatDocumentSize(task.sizeBytes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                task.pageCount?.let {
                    Text(
                        text = "$it 页",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (task.status == OcrTaskStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            task.errorMessage?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            task.note?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (task.status.isRunning) {
                Spacer(Modifier.height(6.dp))
                if (task.progress > 0f) {
                    LinearProgressIndicator(
                        progress = { task.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
        if (task.status == OcrTaskStatus.FAILED || task.status == OcrTaskStatus.CANCELLED) {
            IconButton(enabled = enabled, onClick = onRetry) {
                Icon(Icons.Rounded.Refresh, contentDescription = "重试该文件")
            }
        }
        if (!task.status.isRunning) {
            IconButton(enabled = enabled, onClick = onRemove) {
                Icon(Icons.Rounded.Delete, contentDescription = "移除该文件")
            }
        }
    }
}

@Composable
private fun OcrResultPreviewCard(
    task: OcrBatchTask,
    enabled: Boolean,
    onSave: () -> Unit,
    onUseForImport: () -> Unit
) {
    var expanded by rememberSaveable(task.id) { mutableStateOf(false) }
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("识别结果预览", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    text = task.fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = { expanded = !expanded }) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null
                )
                Text(if (expanded) "收起" else "展开")
            }
        }
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(ShirohaRadius.Md),
            color = ShirohaColors.CardWhite78,
            border = BorderStroke(ShirohaDimens.Hairline, ShirohaColors.LineSoft),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = if (expanded) 460.dp else 120.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            ) {
                Text(
                    text = task.resultMarkdown.orEmpty(),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ActionPillButton(
                icon = Icons.Rounded.Save,
                text = "保存此结果",
                primary = false,
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                onClick = onSave
            )
            ActionPillButton(
                icon = Icons.Rounded.PlayArrow,
                text = "交给 AI 生成题库",
                primary = true,
                enabled = enabled,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                onClick = onUseForImport
            )
        }
        Text(
            text = "只把当前这一份结果送入导入流程，避免一次性发送整批超长文本。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun RecognitionSettingsCard(
    settings: MinerUSettings,
    enabled: Boolean,
    preciseTokenConfigured: Boolean,
    tokenDraft: String,
    tokenVisible: Boolean,
    showAdvanced: Boolean,
    onSettingsChange: (MinerUSettings) -> Unit,
    onTokenDraftChange: (String) -> Unit,
    onTokenVisibilityChange: () -> Unit,
    onSaveToken: () -> Unit,
    onClearToken: () -> Unit,
    onToggleAdvanced: () -> Unit
) {
    // 导出格式至少保留一种：关掉最后一种时直接忽略，避免导出开关变成「什么都不产出」
    val onExportFormatChange: (MinerUSettings, String, Boolean) -> Unit = { current, key, on ->
        val next = if (on) current.exportFormats.toSet() + key else current.exportFormats.toSet() - key
        if (next.isNotEmpty()) {
            onSettingsChange(current.copy(exportFormats = OcrExportFormat.entries.map { it.key }.filter { it in next }))
        }
    }
    GlassCard {
        Text("识别设置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            text = "以下设置对整批文件生效。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RecognitionChoiceTile(
                title = "免费模式",
                desc = "免 Token · 10MB / 20页",
                selected = settings.mode == MinerUMode.FREE,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = { onSettingsChange(settings.copy(mode = MinerUMode.FREE)) }
            )
            RecognitionChoiceTile(
                title = "精准模式",
                desc = "Token · 200MB / 200页",
                selected = settings.mode == MinerUMode.PRECISE,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = { onSettingsChange(settings.copy(mode = MinerUMode.PRECISE)) }
            )
        }

        Spacer(Modifier.height(14.dp))
        Text("文档类型", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RecognitionChoiceTile(
                title = "文字版",
                desc = "已有可选中文本",
                selected = !settings.isOcr,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = { onSettingsChange(settings.copy(isOcr = false)) }
            )
            RecognitionChoiceTile(
                title = "扫描件 OCR",
                desc = "页面主要是图片",
                selected = settings.isOcr,
                enabled = enabled,
                modifier = Modifier.weight(1f),
                onClick = { onSettingsChange(settings.copy(isOcr = true)) }
            )
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = settings.pageRange,
            onValueChange = { onSettingsChange(settings.copy(pageRange = it)) },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text("页码范围（可选）") },
            placeholder = {
                Text(if (settings.mode == MinerUMode.FREE) "例如 1-20" else "例如 2,4-10")
            },
            supportingText = {
                Text(
                    if (settings.mode == MinerUMode.FREE) {
                        "免费模式仅支持单页或连续范围。留空表示全部页面。"
                    } else {
                        "精准模式支持逗号分隔的页码范围；留空表示全部页面。"
                    }
                )
            }
        )
        if (settings.pageRange.isNotBlank() && settings.pageRange.contains(',')) {
            NoticeCard(
                text = "该页码范围将应用到批次中的每个文件，不能逐文件设置。若某个文件页数不足，只有该文件会失败。",
                warning = true
            )
        }

        Spacer(Modifier.height(14.dp))
        Text("导出格式", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "保存识别结果时同时产出这些文件；至少保留一种。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        RecognitionSwitchRow(
            title = "Markdown (.md)",
            desc = "正文文件，图片用相对路径引用到同名文件夹。",
            checked = "md" in settings.exportFormats,
            enabled = enabled,
            onCheckedChange = { onExportFormatChange(settings, "md", it) }
        )
        RecognitionSwitchRow(
            title = "Word (.docx)",
            desc = "同一份内容生成 Word；公式降级为纯文本。",
            checked = "docx" in settings.exportFormats,
            enabled = enabled,
            onCheckedChange = { onExportFormatChange(settings, "docx", it) }
        )
        RecognitionSwitchRow(
            title = "图片文件夹",
            desc = "每个文档独立的 xxx_images 目录，关闭后图片位置写成文字占位。",
            checked = "images" in settings.exportFormats,
            enabled = enabled,
            onCheckedChange = { onExportFormatChange(settings, "images", it) }
        )

        if (settings.mode == MinerUMode.PRECISE) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (preciseTokenConfigured) "MinerU Token · 已安全保存" else "MinerU Token",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (preciseTokenConfigured) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = tokenDraft,
                onValueChange = onTokenDraftChange,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                visualTransformation = if (tokenVisible) VisualTransformation.None else PasswordVisualTransformation(),
                placeholder = { Text(if (preciseTokenConfigured) "留空表示继续使用已保存 Token" else "粘贴 API 管理页创建的 Token") },
                trailingIcon = {
                    IconButton(onClick = onTokenVisibilityChange) {
                        Icon(
                            imageVector = if (tokenVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (tokenVisible) "隐藏 Token" else "显示 Token"
                        )
                    }
                }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionPillButton(
                    icon = Icons.Rounded.Save,
                    text = "保存 Token",
                    primary = false,
                    enabled = enabled && tokenDraft.isNotBlank(),
                    modifier = Modifier.height(42.dp),
                    onClick = onSaveToken
                )
                if (preciseTokenConfigured) {
                    ActionPillButton(
                        icon = Icons.Rounded.Delete,
                        text = "清除",
                        primary = false,
                        enabled = enabled,
                        modifier = Modifier.height(42.dp),
                        onClick = onClearToken
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = onToggleAdvanced,
            enabled = enabled,
            modifier = Modifier.align(Alignment.End)
        ) {
            Icon(
                imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null
            )
            Spacer(Modifier.width(4.dp))
            Text(if (showAdvanced) "收起高级设置" else "高级设置")
        }
        if (showAdvanced) {
            RecognitionSwitchRow(
                title = "识别表格",
                desc = "复杂表格建议使用精准模式。",
                checked = settings.enableTable,
                enabled = enabled,
                onCheckedChange = { onSettingsChange(settings.copy(enableTable = it)) }
            )
            RecognitionSwitchRow(
                title = "识别公式",
                desc = "保留公式的 Markdown / LaTeX 结构。",
                checked = settings.enableFormula,
                enabled = enabled,
                onCheckedChange = { onSettingsChange(settings.copy(enableFormula = it)) }
            )
            Spacer(Modifier.height(8.dp))
            Text("主要语言", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LanguageTile("中英", "ch", settings, enabled, Modifier.weight(1f), onSettingsChange)
                LanguageTile("英文", "en", settings, enabled, Modifier.weight(1f), onSettingsChange)
                LanguageTile("日文", "japan", settings, enabled, Modifier.weight(1f), onSettingsChange)
            }
            if (settings.mode == MinerUMode.PRECISE) {
                Spacer(Modifier.height(12.dp))
                Text("识别模型", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MinerUModelVersion.entries.forEach { model ->
                        RecognitionChoiceTile(
                            title = model.displayName,
                            desc = if (model == MinerUModelVersion.VLM) "复杂版式优先" else "常规文档",
                            selected = settings.modelVersion == model,
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onSettingsChange(settings.copy(modelVersion = model)) }
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("附加导出格式", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("docx" to "Word", "html" to "HTML", "latex" to "LaTeX").forEach { (format, label) ->
                        FilterChip(
                            selected = format in settings.extraFormats,
                            enabled = enabled,
                            label = { Text(label) },
                            onClick = {
                                val formats = if (format in settings.extraFormats) {
                                    settings.extraFormats - format
                                } else {
                                    settings.extraFormats + format
                                }
                                onSettingsChange(settings.copy(extraFormats = formats))
                            }
                        )
                    }
                }
                Text(
                    "选择的格式包含在精准识别结果 ZIP 中，可保存后编辑。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RecognitionChoiceTile(
    title: String,
    desc: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.shirohaNoRippleClickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(ShirohaRadius.Md),
        color = if (selected) ShirohaColors.BrandPrimarySoft else ShirohaColors.CardWhite78,
        border = BorderStroke(
            ShirohaDimens.Hairline,
            if (selected) ShirohaColors.LineSelected else ShirohaColors.LineSoft
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(3.dp))
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecognitionSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shirohaNoRippleClickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LanguageTile(
    title: String,
    value: String,
    settings: MinerUSettings,
    enabled: Boolean,
    modifier: Modifier,
    onSettingsChange: (MinerUSettings) -> Unit
) {
    Surface(
        modifier = modifier.shirohaNoRippleClickable(enabled = enabled) {
            onSettingsChange(settings.copy(language = value))
        },
        shape = RoundedCornerShape(ShirohaRadius.Pill),
        color = if (settings.language == value) ShirohaColors.BrandPrimarySoft else ShirohaColors.CardWhite78,
        border = BorderStroke(
            ShirohaDimens.Hairline,
            if (settings.language == value) ShirohaColors.LineSelected else ShirohaColors.LineSoft
        )
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (settings.language == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

private fun formatDocumentSize(bytes: Long): String {
    return when {
        bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}
