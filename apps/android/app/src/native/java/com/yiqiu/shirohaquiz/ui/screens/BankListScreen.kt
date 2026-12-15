package com.yiqiu.shirohaquiz.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.core.anki.AnkiExporter
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.state.QuizBank
import com.yiqiu.shirohaquiz.state.QuizFolder
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.components.SettingsGroup
import com.yiqiu.shirohaquiz.ui.components.SettingsItem
import com.yiqiu.shirohaquiz.ui.components.SettingsItemDivider
import com.yiqiu.shirohaquiz.ui.components.ShirohaDangerConfirmDialog
import com.yiqiu.shirohaquiz.ui.components.shirohaNoRippleClickable
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 题库管理：文件管理器式的下钻导航。
 *
 * 文件夹层级由 [QuizFolder.parentId] 决定，根目录为 null；
 * 题库通过 [QuizBank.folderId] 挂在某个文件夹下（null 即根目录）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BankListScreen(
    onBack: () -> Unit,
    onOpenQuestionSearch: () -> Unit,
    onOpenBankDetail: (String) -> Unit,
    onOpenImport: () -> Unit,
    onOpenPractice: (String) -> Unit = {},
    folderId: String? = null,
    onFolderIdChange: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val exportScope = rememberCoroutineScope()
    val activeBank = QuizRepository.activeBank()
    // 目录层级由上层托管：从刷题模式返回时仍停在原来的文件夹
    var currentFolderId by remember(folderId) { mutableStateOf(folderId) }
    val enterFolder: (String?) -> Unit = { target ->
        currentFolderId = target
        onFolderIdChange(target)
    }

    // 被删除的文件夹不应继续作为当前目录。
    if (currentFolderId != null && QuizRepository.folders.none { it.id == currentFolderId }) {
        enterFolder(null)
    }

    val path = QuizRepository.folderPath(currentFolderId)
    val childFolders = QuizRepository.foldersIn(currentFolderId)
    val childBanks = QuizRepository.banksInFolder(currentFolderId)

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var createFolderName by remember { mutableStateOf("") }
    var renameFolderTarget by remember { mutableStateOf<QuizFolder?>(null) }
    var renameFolderText by remember { mutableStateOf("") }
    var deleteFolderTarget by remember { mutableStateOf<QuizFolder?>(null) }
    var renameBankTarget by remember { mutableStateOf<QuizBank?>(null) }
    var renameBankText by remember { mutableStateOf("") }
    var moveBankTarget by remember { mutableStateOf<QuizBank?>(null) }
    var deleteBankTarget by remember { mutableStateOf<QuizBank?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text(if (currentFolderId == null) "新建文件夹" else "在“${path.lastOrNull()?.name}”中新建文件夹") },
            text = {
                OutlinedTextField(
                    value = createFolderName,
                    onValueChange = { createFolderName = it.take(40) },
                    label = { Text("文件夹名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (createFolderName.isNotBlank()) {
                        QuizRepository.createFolder(context, createFolderName, currentFolderId)
                    }
                    createFolderName = ""
                    showCreateFolderDialog = false
                }) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { showCreateFolderDialog = false }) { Text("取消") } }
        )
    }

    renameFolderTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { renameFolderTarget = null },
            title = { Text("重命名文件夹") },
            text = {
                OutlinedTextField(
                    value = renameFolderText,
                    onValueChange = { renameFolderText = it.take(40) },
                    label = { Text("文件夹名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameFolderText.isNotBlank()) {
                        QuizRepository.renameFolder(context, folder.id, renameFolderText)
                    }
                    renameFolderTarget = null
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameFolderTarget = null }) { Text("取消") } }
        )
    }

    deleteFolderTarget?.let { folder ->
        val bankCount = QuizRepository.banks.count { it.folderId == folder.id }
        val subFolderCount = QuizRepository.folders.count { it.parentId == folder.id }
        ShirohaDangerConfirmDialog(
            title = "删除文件夹？",
            message = "“${folder.name}”下的 $bankCount 个题库与 $subFolderCount 个子文件夹会移动到上一级，题库内容不会被删除。",
            confirmText = "删除文件夹",
            onDismiss = { deleteFolderTarget = null },
            onConfirm = {
                QuizRepository.deleteFolder(context, folder.id)
                deleteFolderTarget = null
            }
        )
    }

    renameBankTarget?.let { bank ->
        AlertDialog(
            onDismissRequest = { renameBankTarget = null },
            title = { Text("重命名题库") },
            text = {
                OutlinedTextField(
                    value = renameBankText,
                    onValueChange = { renameBankText = it },
                    label = { Text("题库名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameBankText.isNotBlank()) {
                        QuizRepository.renameBank(context, bank.id, renameBankText)
                    }
                    renameBankTarget = null
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameBankTarget = null }) { Text("取消") } }
        )
    }

    moveBankTarget?.let { bank ->
        val options = listOf<QuizFolder?>(null) + QuizRepository.folders.sortedBy { it.name }
        AlertDialog(
            onDismissRequest = { moveBankTarget = null },
            title = { Text("移动到文件夹") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(options.size) { index ->
                        val folder = options[index]
                        val label = if (folder == null) {
                            "根目录"
                        } else {
                            QuizRepository.folderPath(folder.id).joinToString(" / ") { it.name }
                        }
                        val selected = bank.folderId == folder?.id
                        SettingsItem(
                            title = label,
                            icon = if (folder == null) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                            showChevron = false,
                            onClick = {
                                QuizRepository.moveBankToFolder(context, bank.id, folder?.id)
                                moveBankTarget = null
                            },
                            trailing = if (selected) {
                                { Icon(Icons.Rounded.Check, contentDescription = "当前所在文件夹", tint = MaterialTheme.colorScheme.primary) }
                            } else {
                                null
                            }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moveBankTarget = null }) { Text("关闭") } }
        )
    }

    deleteBankTarget?.let { bank ->
        ShirohaDangerConfirmDialog(
            title = "确认删除题库？",
            message = "将删除“${bank.name}”，并清理这份题库关联的错题、斩题和学习记录。操作不可撤销。",
            confirmText = "确认删除",
            onDismiss = { deleteBankTarget = null },
            onConfirm = {
                QuizRepository.deleteBank(context, bank.id)
                deleteBankTarget = null
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = ShirohaSpacing.Xl,
                end = ShirohaSpacing.Xl,
                top = ShirohaSpacing.Md,
                bottom = 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { if (currentFolderId == null) onBack() else enterFolder(path.getOrNull(path.size - 2)?.id) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (currentFolderId == null) "返回" else "上一级"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "题库管理",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "当前题库：${activeBank?.name ?: "未选择题库"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item { BankBreadcrumb(path.map { it.name }, onNavigate = { depth -> enterFolder(path.getOrNull(depth - 1)?.id) }) }

            item {
                SettingsGroup(title = "入口") {
                    SettingsItem(
                        title = "搜索题目",
                        subtitle = "搜题干、选项、答案或解析",
                        icon = Icons.Rounded.Search,
                        showChevron = true,
                        onClick = onOpenQuestionSearch
                    )
                    SettingsItemDivider()
                    SettingsItem(
                        title = "导入题库",
                        subtitle = "从文件或 PDF 解析导入",
                        icon = Icons.Rounded.UploadFile,
                        showChevron = true,
                        onClick = onOpenImport
                    )
                }
            }

            if (childFolders.isNotEmpty()) {
                item {
                    SettingsGroup(title = "文件夹", footer = "点击下钻，右侧菜单可重命名或删除") {
                        childFolders.forEachIndexed { index, folder ->
                            if (index > 0) SettingsItemDivider()
                            FolderRow(
                                folder = folder,
                                bankCount = QuizRepository.banks.count { it.folderId == folder.id },
                                questionCount = QuizRepository.banks.filter { it.folderId == folder.id }.sumOf { it.questions.size },
                                onOpen = { enterFolder(folder.id) },
                                onRename = {
                                    renameFolderTarget = folder
                                    renameFolderText = folder.name
                                },
                                onDelete = { deleteFolderTarget = folder }
                            )
                        }
                    }
                }
            }

            if (childBanks.isNotEmpty()) {
                item {
                    SettingsGroup(title = "题库", footer = "点击题库直接进入刷题模式，右侧菜单管理") {
                        childBanks.forEachIndexed { index, bank ->
                            if (index > 0) SettingsItemDivider()
                            BankRow(
                                bank = bank,
                                isActive = bank.id == activeBank?.id,
                                onOpen = {
                                    // 单击直达刷题模式：先切到该题库，再带上 bankId 打开练习设置
                                    QuizRepository.setActiveBank(context, bank.id)
                                    onOpenPractice(bank.id)
                                },
                                onDetail = { onOpenBankDetail(bank.id) },
                                onSetActive = { QuizRepository.setActiveBank(context, bank.id) },
                                onExportAnki = {
                                    exportScope.launch {
                                        val message = withContext(Dispatchers.IO) {
                                            runCatching { exportBankToAnki(context, bank) }
                                                .getOrElse { "导出失败：${it.message ?: "未知错误"}" }
                                        }
                                        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                                    }
                                },
                                onRename = {
                                    renameBankTarget = bank
                                    renameBankText = bank.name
                                },
                                onMove = { moveBankTarget = bank },
                                onDelete = { deleteBankTarget = bank }
                            )
                        }
                    }
                }
            }

            if (childFolders.isEmpty() && childBanks.isEmpty()) {
                item {
                    BankEmptyState(
                        isRoot = currentFolderId == null,
                        onCreateFolder = {
                            createFolderName = ""
                            showCreateFolderDialog = true
                        },
                        onImport = onOpenImport
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateSheet = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            shape = CircleShape,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "新建")
        }
    }

    if (showCreateSheet) {
        ModalBottomSheet(
            onDismissRequest = { showCreateSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "新建",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                SettingsItem(
                    title = "新建文件夹",
                    subtitle = if (currentFolderId == null) "在根目录创建" else "在“${path.lastOrNull()?.name.orEmpty()}”中创建",
                    icon = Icons.Rounded.CreateNewFolder,
                    showChevron = false,
                    onClick = {
                        showCreateSheet = false
                        createFolderName = ""
                        showCreateFolderDialog = true
                    }
                )
                SettingsItem(
                    title = "导入题库",
                    subtitle = "从文件或粘贴文本导入",
                    icon = Icons.Rounded.UploadFile,
                    showChevron = false,
                    onClick = {
                        showCreateSheet = false
                        onOpenImport()
                    }
                )
            }
        }
    }
}

@Composable
private fun BankBreadcrumb(names: List<String>, onNavigate: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BreadcrumbNode(text = "全部题库", selected = names.isEmpty(), onClick = { onNavigate(0) })
        names.forEachIndexed { index, name ->
            Text(
                text = "›",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            BreadcrumbNode(text = name, selected = index == names.lastIndex, onClick = { onNavigate(index + 1) })
        }
    }
}

@Composable
private fun BreadcrumbNode(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .shirohaNoRippleClickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp)
    )
}

@Composable
private fun FolderRow(
    folder: QuizFolder,
    bankCount: Int,
    questionCount: Int,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    SettingsItem(
        title = folder.name,
        subtitle = "$bankCount 个题库 · $questionCount 题",
        icon = Icons.Rounded.Folder,
        onClick = onOpen,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "文件夹菜单")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("重命名") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = { menuExpanded = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text("删除文件夹") },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "进入文件夹",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    )
}

@Composable
private fun BankRow(
    bank: QuizBank,
    isActive: Boolean,
    onOpen: () -> Unit,
    onDetail: () -> Unit,
    onSetActive: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onExportAnki: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val typeSummary = buildString {
        val single = bank.questions.count { it.type == com.yiqiu.shirohaquiz.importer.model.QuestionType.SINGLE }
        val multiple = bank.questions.count { it.type == com.yiqiu.shirohaquiz.importer.model.QuestionType.MULTIPLE }
        val judge = bank.questions.count { it.type == com.yiqiu.shirohaquiz.importer.model.QuestionType.JUDGE }
        append("${bank.questions.size} 题 · 单选 $single / 多选 $multiple / 判断 $judge")
    }
    SettingsItem(
        title = bank.name,
        subtitle = typeSummary,
        icon = Icons.AutoMirrored.Rounded.MenuBook,
        onClick = onOpen,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "题库菜单")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("查看详情") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                            onClick = { menuExpanded = false; onDetail() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isActive) "已是当前题库" else "设为当前题库") },
                            leadingIcon = { Icon(Icons.Rounded.Check, contentDescription = null) },
                            enabled = !isActive,
                            onClick = { menuExpanded = false; onSetActive() }
                        )
                        DropdownMenuItem(
                            text = { Text("重命名") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = { menuExpanded = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text("导出为 Anki 卡组") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                            onClick = { menuExpanded = false; onExportAnki() }
                        )
                        DropdownMenuItem(
                            text = { Text("移动到文件夹") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
                            onClick = { menuExpanded = false; onMove() }
                        )
                        DropdownMenuItem(
                            text = { Text("删除题库") },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                            onClick = { menuExpanded = false; onDelete() }
                        )
                    }
                }
                if (isActive) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "当前题库",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f),
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "设为当前题库",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    )
}

@Composable
private fun BankEmptyState(
    isRoot: Boolean,
    onCreateFolder: () -> Unit,
    onImport: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(56.dp)
        )
        Text(
            text = if (isRoot) "还没有题库" else "这个文件夹是空的",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = if (isRoot) "先新建一个文件夹，或直接导入题库文件" else "可以在这里新建子文件夹，或把题库移动进来",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = onCreateFolder) { Text("新建文件夹") }
            TextButton(onClick = onImport) { Text("导入题库") }
        }
    }
}

/** 把题库导出为 .apkg；优先落进工作区 inbox，没设工作区就写到应用外部私有目录。 */
private suspend fun exportBankToAnki(context: android.content.Context, bank: QuizBank): String {
    if (bank.questions.isEmpty()) return "「${bank.name}」是空题库，没有可导出的题目。"
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val safeName = bank.name.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(32).ifBlank { "quiz" }
    val fileName = "Anki_${safeName}_$stamp.apkg"
    val temp = File(context.cacheDir, "anki_export").apply { mkdirs() }.resolve(fileName)
    val result = AnkiExporter.export(bank, temp, deckName = bank.name, includeMedia = true)
    try {
        val fs = VaultWorkspace.workspaceFs(context)
        if (fs != null) {
            val path = "${VaultWorkspace.INBOX_DIR}/$fileName"
            if (!fs.write(path, temp.readBytes())) return "写入工作区失败：$path"
            return "已导出 ${result.questionCount} 题到工作区 $path（${result.mediaCount} 个媒体）。"
        }
        val externalDir = context.getExternalFilesDir("anki") ?: File(context.filesDir, "anki")
        externalDir.mkdirs()
        val target = File(externalDir, fileName)
        temp.copyTo(target, overwrite = true)
        return "已导出 ${result.questionCount} 题到 ${target.absolutePath}（未设置工作区）。"
    } finally {
        temp.delete()
    }
}
