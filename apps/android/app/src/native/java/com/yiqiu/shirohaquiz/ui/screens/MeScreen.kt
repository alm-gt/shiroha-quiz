package com.yiqiu.shirohaquiz.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import com.yiqiu.shirohaquiz.ui.components.shirohaNoRippleClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.R
import com.yiqiu.shirohaquiz.ai.ShirohaAiClient
import com.yiqiu.shirohaquiz.state.QuizBank
import com.yiqiu.shirohaquiz.api.LocalApiController
import com.yiqiu.shirohaquiz.api.LocalApiSettings
import com.yiqiu.shirohaquiz.core.text.HtmlRenderPolicy
import com.yiqiu.shirohaquiz.inbox.InboxImportLog
import com.yiqiu.shirohaquiz.inbox.InboxImporter
import com.yiqiu.shirohaquiz.plugins.PluginRepository
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.components.ActionPillButton
import com.yiqiu.shirohaquiz.ui.components.GlassCard
import com.yiqiu.shirohaquiz.ui.components.IllustrationHeroCard
import com.yiqiu.shirohaquiz.ui.components.NoticeCard
import com.yiqiu.shirohaquiz.ui.components.SegmentedSwitch
import com.yiqiu.shirohaquiz.ui.components.SettingsGroup
import com.yiqiu.shirohaquiz.ui.components.SettingsItem
import com.yiqiu.shirohaquiz.ui.components.SettingsItemDivider
import com.yiqiu.shirohaquiz.ui.components.SettingsSegmentedItem
import com.yiqiu.shirohaquiz.ui.components.SettingsSliderItem
import com.yiqiu.shirohaquiz.ui.components.SettingsSwitchItem
import com.yiqiu.shirohaquiz.ui.components.ShirohaDangerConfirmDialog
import com.yiqiu.shirohaquiz.ui.components.ShirohaHeader
import com.yiqiu.shirohaquiz.ui.theme.ShirohaColors
import com.yiqiu.shirohaquiz.ui.theme.ShirohaDimens
import com.yiqiu.shirohaquiz.ui.theme.ShirohaRadius
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MeScreen(
    onOpenRecords: () -> Unit,
    onOpenAppearancePreference: () -> Unit,
    onOpenPracticePreference: () -> Unit,
    onOpenWrongBookPreference: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenDataManagement: () -> Unit,
    onOpenStandardFormat: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val darkEnabled = QuizRepository.darkThemeEnabled
    // 崩溃标记只在用户真正去看日志前存在；一进日志页就消费掉，避免永远挂着横幅
    var crashReport by remember { mutableStateOf(com.yiqiu.shirohaquiz.core.logging.AppLog.lastCrash(context)) }
    val themeOptions = listOf("浅色", "深色")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = ShirohaSpacing.Xl,
            top = ShirohaSpacing.Sm,
            end = ShirohaSpacing.Xl,
            bottom = ShirohaSpacing.Xxl
        ),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Xl)
    ) {
        item {
            ShirohaHeader(kicker = "Me", title = "设置与资料", subtitle = "")
        }

        crashReport?.let { report ->
            item {
                SettingsGroup(title = "上次运行异常") {
                    SettingsItem(
                        icon = Icons.Rounded.ReportProblem,
                        title = "上次异常退出，查看日志",
                        subtitle = report.lineSequence().firstOrNull { it.contains("设备：") }?.trim()
                            ?: "已记录崩溃报告，可导出排查",
                        showChevron = true,
                        onClick = {
                            com.yiqiu.shirohaquiz.core.logging.AppLog.clearLastCrash(context)
                            crashReport = null
                            onOpenLogs()
                        }
                    )
                }
            }
        }

        item {
            SettingsGroup(title = "备考") {
                SettingsItem(
                    icon = Icons.Rounded.Tune,
                    title = "刷题偏好",
                    subtitle = "答题方式、组题与切题设置",
                    showChevron = true,
                    onClick = onOpenPracticePreference
                )
                SettingsItemDivider()
                SettingsItem(
                    icon = Icons.AutoMirrored.Rounded.FactCheck,
                    title = "错题本",
                    subtitle = "错题收录、掌握与智能复习",
                    showChevron = true,
                    onClick = onOpenWrongBookPreference
                )
                SettingsItemDivider()
                SettingsItem(
                    icon = Icons.Rounded.AutoStories,
                    title = "学习记录",
                    subtitle = "每次练习的成绩与用时",
                    showChevron = true,
                    onClick = onOpenRecords
                )
            }
        }

        item {
            SettingsGroup(title = "题库") {
                SettingsItem(
                    icon = Icons.Rounded.Save,
                    title = "数据管理",
                    subtitle = "题库导入导出、备份与清理",
                    showChevron = true,
                    onClick = onOpenDataManagement
                )
                SettingsItemDivider()
                SettingsItem(
                    icon = Icons.AutoMirrored.Rounded.Article,
                    title = "标准导入格式",
                    subtitle = "查看题库、答案与解析格式",
                    showChevron = true,
                    onClick = onOpenStandardFormat
                )
            }
        }

        item {
            SettingsGroup(title = "应用") {
                SettingsItem(
                    icon = Icons.Rounded.DarkMode,
                    title = "主题",
                    subtitle = if (darkEnabled) "当前为深色模式" else "当前为浅色模式",
                    trailing = {
                        SegmentedSwitch(
                            options = themeOptions,
                            selectedIndex = if (darkEnabled) 1 else 0,
                            onSelected = { index ->
                                QuizRepository.setDarkThemeEnabled(context, index == 1)
                            },
                            modifier = Modifier.width(132.dp)
                        )
                    }
                )
                SettingsItemDivider()
                SettingsItem(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "AI 设置",
                    subtitle = "接口配置、导入辅助与题目分析",
                    showChevron = true,
                    onClick = onOpenAiSettings
                )
                SettingsItemDivider()
                SettingsItem(
                    icon = Icons.Rounded.Settings,
                    title = "外观偏好",
                    subtitle = "动画、开屏图与图标",
                    showChevron = true,
                    onClick = onOpenAppearancePreference
                )
                SettingsItemDivider()
                SettingsItem(
                    icon = Icons.Rounded.Description,
                    title = "关于 Shiroha Quiz",
                    subtitle = "版本、项目与开源信息",
                    showChevron = true,
                    onClick = onOpenAbout
                )
            }
        }
    }
}


@Composable
fun DataManagementScreen(
    onBack: () -> Unit,
    onOpenCloudBackup: () -> Unit,
    onOpenLogs: () -> Unit
) {
    val context = LocalContext.current
    var statusText by remember { mutableStateOf<String?>(null) }
    var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    var showBankExportDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var selectedBankIds by remember { mutableStateOf(QuizRepository.banks.map { it.id }.toSet()) }
    var vaultLabel by remember {
        mutableStateOf(com.yiqiu.shirohaquiz.core.vault.VaultWorkspace.displayName(context))
    }
    var pluginSource by remember {
        mutableStateOf(com.yiqiu.shirohaquiz.plugins.PluginRepository.sourceLabel(context))
    }
    var pluginCatalog by remember {
        mutableStateOf(com.yiqiu.shirohaquiz.plugins.PluginRepository.listPlugins(context))
    }
    var inboxLogs by remember {
        mutableStateOf(com.yiqiu.shirohaquiz.inbox.InboxImportLog.entries(context))
    }
    var showImportLogDialog by remember { mutableStateOf(false) }
    var apiEnabled by remember { mutableStateOf(com.yiqiu.shirohaquiz.api.LocalApiSettings.enabled(context)) }
    var apiRunning by remember { mutableStateOf(com.yiqiu.shirohaquiz.api.LocalApiController.isRunning()) }
    var apiIp by remember { mutableStateOf(com.yiqiu.shirohaquiz.api.LocalApiController.lanIp()) }
    var apiToken by remember { mutableStateOf(com.yiqiu.shirohaquiz.api.LocalApiSettings.token(context)) }
    var apiAnonymous by remember { mutableStateOf(com.yiqiu.shirohaquiz.api.LocalApiSettings.allowAnonymous(context)) }
    var apiLocalOnly by remember { mutableStateOf(com.yiqiu.shirohaquiz.api.LocalApiSettings.localOnly(context)) }
    var apiError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun reloadPlugins(): Int {
        com.yiqiu.shirohaquiz.ui.text.MathPluginHost.invalidate()
        pluginCatalog = com.yiqiu.shirohaquiz.plugins.PluginRepository.listPlugins(context)
        pluginSource = com.yiqiu.shirohaquiz.plugins.PluginRepository.sourceLabel(context)
        val (css, js) = com.yiqiu.shirohaquiz.plugins.PluginRepository.enabledCounts(context)
        return css + js
    }

    fun togglePlugin(name: String, enabled: Boolean) {
        com.yiqiu.shirohaquiz.plugins.PluginSettings.setEnabled(context, name, enabled)
        reloadPlugins()
        statusText = "${if (enabled) "已启用" else "已关闭"}：$name"
    }

    val vaultLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = com.yiqiu.shirohaquiz.core.vault.VaultWorkspace.setTreeUri(context, uri)
        com.yiqiu.shirohaquiz.ui.text.MathPluginHost.invalidate()
        vaultLabel = com.yiqiu.shirohaquiz.core.vault.VaultWorkspace.displayName(context)
        pluginSource = com.yiqiu.shirohaquiz.plugins.PluginRepository.sourceLabel(context)
        pluginCatalog = com.yiqiu.shirohaquiz.plugins.PluginRepository.listPlugins(context)
        statusText = if (ok) {
            "工作区已设为：${vaultLabel ?: "所选目录"}（插件取自 plugins/ 文件夹）"
        } else {
            "已选择目录，但系统未授予持久权限；重启后可能失效。"
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val bytes = pendingExportBytes
        if (uri != null && bytes != null) {
            val ok = writeBytesToUri(context, uri, bytes)
            statusText = if (ok) "已导出 ZIP 备份到所选位置。" else "导出失败：无法写入文件。"
        }
        pendingExportBytes = null
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fileName = queryDisplayName(context, uri)
        val fileSizeCheck = checkBackupFileSize(context, uri, fileName)
        if (fileSizeCheck.blockMessage != null) {
            statusText = fileSizeCheck.blockMessage
            return@rememberLauncherForActivityResult
        }
        statusText = fileSizeCheck.warnMessage ?: "正在读取备份：$fileName"
        val bytes = readBytesFromUri(context, uri)
        statusText = if (bytes == null || bytes.isEmpty()) {
            "导入失败：没有读取到有效内容。"
        } else {
            val result = QuizRepository.importBackupBytes(context, fileName, bytes)
            fileSizeCheck.warnMessage?.let { "$it\n$result" } ?: result
        }
        selectedBankIds = QuizRepository.banks.map { it.id }.toSet()
    }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
    ) {
        ShirohaHeader(
            kicker = "Data",
            title = "数据管理",
            subtitle = "管理本地题库导入、导出、备份和清除。"
        )

        SettingsGroup(
            title = "题库与备份",
            footer = statusText
        ) {
            SettingsItem(
                title = "导入题库",
                subtitle = "导入 ZIP / JSON 备份",
                icon = Icons.Rounded.FileOpen,
                showChevron = true,
                onClick = {
                    importBackupLauncher.launch(arrayOf("application/zip", "application/json", "text/*", "*/*"))
                }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "导出题库",
                subtitle = "多选题库单独导出",
                icon = Icons.Rounded.Description,
                showChevron = true,
                onClick = {
                    selectedBankIds = QuizRepository.banks.map { it.id }.toSet()
                    showBankExportDialog = true
                }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "导出全部",
                subtitle = "完整备份，含错题本与记忆曲线",
                icon = Icons.Rounded.Save,
                showChevron = true,
                onClick = {
                    pendingExportBytes = QuizRepository.exportFullBackupZip()
                    createDocumentLauncher.launch("shiroha_full_backup_${backupTimeStamp()}.zip")
                }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "清除数据",
                subtitle = "删除本地全部数据，需二次确认",
                icon = Icons.Rounded.Delete,
                onClick = { showClearDialog = true }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "运行日志",
                subtitle = "查看崩溃与运行日志，可导出到工作区",
                icon = Icons.Rounded.ReportProblem,
                showChevron = true,
                onClick = onOpenLogs
            )
        }

        val pluginEntries = pluginCatalog
        val cssPlugins = pluginEntries.filter { it.type == PluginRepository.PluginType.CSS }
        val jsPlugins = pluginEntries.filter { it.type == PluginRepository.PluginType.JS }
        val enabledCss = cssPlugins.count { it.enabled }
        val enabledJs = jsPlugins.count { it.enabled }

        Text(
            text = "已启用 $enabledCss 个样式，$enabledJs 个脚本",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )

        SettingsGroup(
            title = "工作区与插件",
            footer = "工作区目录下的 plugins/ 存放 .css / .js 插件，开关改动立即生效。" +
                "支持自动导入 .txt / .md / .json / .csv / .xlsx / .docx。如需解析 PDF，请手动操作。"
        ) {
            SettingsItem(
                title = "设置工作区",
                subtitle = vaultLabel?.let { "当前：$it" } ?: "未设置，使用内置插件",
                icon = Icons.Rounded.Settings,
                showChevron = true,
                onClick = { vaultLauncher.launch(null) }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "重新加载插件",
                subtitle = "当前来源：$pluginSource",
                icon = Icons.Rounded.Tune,
                onClick = {
                    val count = reloadPlugins()
                    statusText = if (count == 0) "没有找到插件文件。" else "已加载 $count 个启用的插件文件。"
                }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "扫描 Inbox",
                subtitle = "手动检查工作区 inbox/ 是否有新文件",
                icon = Icons.Rounded.FileOpen,
                onClick = {
                    statusText = "正在扫描 inbox/ …"
                    scope.launch {
                        val outcome = runCatching { InboxImporter.run(context) }.getOrNull()
                        statusText = when {
                            outcome == null -> "未设置工作区，无法扫描 inbox/。"
                            outcome.isEmpty -> "inbox/ 里没有需要导入的新文件。"
                            else -> "导入 ${outcome.importedBanks.size} 个题库，失败 ${outcome.failures.size} 个。"
                        }
                    }
                }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "导入日志",
                subtitle = "最近 ${inboxLogs.size} 条后台导入记录",
                icon = Icons.Rounded.Description,
                showChevron = true,
                onClick = {
                    inboxLogs = InboxImportLog.entries(context)
                    showImportLogDialog = true
                }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "清除工作区授权",
                subtitle = "恢复为内置插件",
                icon = Icons.Rounded.Delete,
                onClick = {
                    com.yiqiu.shirohaquiz.core.vault.VaultWorkspace.clear(context)
                    com.yiqiu.shirohaquiz.ui.text.MathPluginHost.invalidate()
                    vaultLabel = null
                    pluginSource = "内置"
                    reloadPlugins()
                    statusText = "已清除工作区，插件回退到内置版本。"
                }
            )
        }

        SettingsGroup(title = "样式扩展 (CSS)", footer = if (cssPlugins.isEmpty()) null else null) {
            if (cssPlugins.isEmpty()) {
                SettingsItem(title = "暂无扩展", subtitle = "把 .css 文件放进工作区 plugins/ 即可", enabled = false)
            } else {
                cssPlugins.forEachIndexed { index, entry ->
                    if (index > 0) SettingsItemDivider()
                    SettingsSwitchItem(
                        title = entry.name,
                        checked = entry.enabled,
                        onCheckedChange = { checked -> togglePlugin(entry.name, checked) }
                    )
                }
            }
        }

        SettingsGroup(title = "功能扩展 (JS)", footer = null) {
            if (jsPlugins.isEmpty()) {
                SettingsItem(title = "暂无扩展", subtitle = "把 .js 文件放进工作区 plugins/ 即可", enabled = false)
            } else {
                jsPlugins.forEachIndexed { index, entry ->
                    if (index > 0) SettingsItemDivider()
                    SettingsSwitchItem(
                        title = entry.name,
                        checked = entry.enabled,
                        onCheckedChange = { checked -> togglePlugin(entry.name, checked) }
                    )
                }
            }
        }

        SettingsGroup(
            title = "AI 控制接口 (Local API)",
            footer = "局域网内可访问：GET /api/v1/ping、GET /api/v1/status、GET /api/v1/banks、" +
                "POST /api/v1/import、POST /api/v1/sync、POST /api/v1/plugins。" +
                "除 /api/v1/ping 外都需要请求头 Authorization: Bearer <令牌>。" +
                "MCP 支持两种接法：GET /mcp（Accept: text/event-stream）走 SSE，" +
                "POST /mcp 走 Streamable HTTP（一问一答，直接返回 JSON）。" +
                "\n自检：用手机浏览器打开 http://127.0.0.1:${LocalApiSettings.DEFAULT_PORT}/api/v1/ping ，" +
                "能看到 pong 就说明服务真的活着。" +
                "\n若浏览器访问 127.0.0.1 超时，请检查是否开启了 VPN 或系统代理" +
                "（代理会把回环流量也劫走），关闭后重试；仍失败可看 adb logcat -s ShirohaMcp。"
        ) {
            SettingsSwitchItem(
                title = "启用本地接口",
                subtitle = when {
                    apiRunning -> "运行中 · ${apiLocalOnly.let { if (it) "127.0.0.1" else "0.0.0.0" }}:${LocalApiSettings.DEFAULT_PORT}"
                    apiError != null -> "启动失败：$apiError"
                    else -> "已关闭"
                },
                checked = apiEnabled,
                onCheckedChange = { checked ->
                    // toggle 内部保证「启动失败即回滚」，UI 只负责如实显示结果
                    val result = LocalApiController.toggle(context, checked)
                    val ok = result.enabled == checked
                    apiEnabled = result.enabled
                    apiError = result.error
                    apiRunning = LocalApiController.isRunning()
                    apiIp = LocalApiController.lanIp()
                    if (checked && !ok) {
                        android.widget.Toast.makeText(
                            context,
                            "本地接口启动失败：${apiError ?: "端口被占用"}",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                    statusText = when {
                        !checked -> "本地接口已关闭。"
                        ok -> "本地接口已启动：http://${LocalApiController.displayHost(context)}:${LocalApiSettings.DEFAULT_PORT}"
                        else -> "启动失败：${apiError ?: "端口被占用"}"
                    }
                }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "仅本机访问（127.0.0.1）",
                subtitle = "开启后只监听回环地址，局域网其它设备连不上；关闭则监听 0.0.0.0 供同网段访问。",
                checked = apiLocalOnly,
                onCheckedChange = { checked ->
                    LocalApiSettings.setLocalOnly(context, checked)
                    apiLocalOnly = checked
                    if (LocalApiController.isRunning()) LocalApiController.restart(context)
                    apiRunning = LocalApiController.isRunning()
                    apiIp = LocalApiController.lanIp()
                    statusText = if (checked) {
                        "已切换为仅本机访问：http://127.0.0.1:${LocalApiSettings.DEFAULT_PORT}"
                    } else {
                        "已允许局域网访问：http://${apiIp ?: "127.0.0.1"}:${LocalApiSettings.DEFAULT_PORT}"
                    }
                }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "局域网免密访问",
                subtitle = "开启后同一 WiFi 下任何设备均可控制，请仅在可信网络使用。",
                checked = apiAnonymous,
                onCheckedChange = { checked ->
                    LocalApiSettings.setAllowAnonymous(context, checked)
                    apiAnonymous = checked
                    if (LocalApiController.isRunning()) {
                        LocalApiController.stop()
                        LocalApiController.start(context)
                    }
                    apiRunning = LocalApiController.isRunning()
                    statusText = if (checked) {
                        "已开启免密访问：同一 WiFi 下无需令牌。用完请及时关闭。"
                    } else {
                        "已关闭免密访问，恢复令牌校验。"
                    }
                }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "局域网地址",
                subtitle = "http://${if (apiLocalOnly) "127.0.0.1" else (apiIp ?: "127.0.0.1")}:${LocalApiSettings.DEFAULT_PORT}",
                icon = Icons.Rounded.Tune
            )
            SettingsItemDivider()
            SettingsItem(
                title = "访问令牌",
                subtitle = if (apiAnonymous) {
                    "免密访问已开启，客户端可不带令牌。令牌：$apiToken"
                } else {
                    "请求头格式：Authorization: Bearer $apiToken"
                },
                icon = Icons.Rounded.Settings,
                showChevron = true,
                onClick = {
                    copyToClipboard(context, apiToken)
                    statusText = "令牌已复制到剪贴板。"
                }
            )
            SettingsItemDivider()
            SettingsItem(
                title = "重置令牌",
                subtitle = "旧令牌立即失效",
                icon = Icons.Rounded.Delete,
                onClick = {
                    apiToken = LocalApiSettings.regenerateToken(context)
                    if (LocalApiController.isRunning()) {
                        LocalApiController.stop()
                        LocalApiController.start(context)
                    }
                    statusText = "令牌已重置。"
                }
            )
        }

        SettingsGroup(title = "云端") {
            SettingsItem(
                title = "云端备份",
                subtitle = "WebDAV 备份与恢复",
                icon = Icons.Rounded.CloudUpload,
                showChevron = true,
                onClick = onOpenCloudBackup
            )
        }
        BackToSettingsButton(onBack = onBack)
    }

    if (showBankExportDialog) {
        BankExportDialog(
            banks = QuizRepository.banks,
            selectedBankIds = selectedBankIds,
            onSelectedChange = { selectedBankIds = it },
            onDismiss = { showBankExportDialog = false },
            onExport = {
                if (selectedBankIds.isEmpty()) {
                    statusText = "请至少选择一个题库。"
                } else {
                    pendingExportBytes = QuizRepository.exportBanksBackupZip(selectedBankIds)
                    createDocumentLauncher.launch("shiroha_selected_banks_${backupTimeStamp()}.zip")
                }
                showBankExportDialog = false
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("确认清除本地全部数据？") },
            text = { Text("这会删除本地题库、错题本、学习记录和当前状态。操作不可撤销，建议先导出全部数据。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        QuizRepository.clearAllLocalData(context)
                        selectedBankIds = emptySet()
                        statusText = "已清除本地全部数据。"
                        showClearDialog = false
                    }
                ) { Text("确认清除") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("取消") }
            }
        )
    }

    if (showImportLogDialog) {
        AlertDialog(
            onDismissRequest = { showImportLogDialog = false },
            title = { Text("Inbox 导入日志") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (inboxLogs.isEmpty()) {
                        Text("还没有导入记录。把文件放进工作区的 inbox/ 后冷启动 App，或点「扫描 Inbox」。")
                    } else {
                        inboxLogs.forEach { entry ->
                            Text(
                                text = entry.format(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (entry.ok) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showImportLogDialog = false }) { Text("关闭") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        InboxImportLog.clear(context)
                        inboxLogs = emptyList()
                    }
                ) { Text("清空日志") }
            }
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    manager.setPrimaryClip(android.content.ClipData.newPlainText("Shiroha Local API Token", text))
}

@Composable
private fun BankExportDialog(
    banks: List<QuizBank>,
    selectedBankIds: Set<String>,
    onSelectedChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
    onExport: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择要导出的题库") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (banks.isEmpty()) {
                    Text("当前没有可导出的题库。")
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .shirohaNoRippleClickable {
                                onSelectedChange(if (selectedBankIds.size == banks.size) emptySet() else banks.map { it.id }.toSet())
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = selectedBankIds.size == banks.size,
                            onCheckedChange = { checked ->
                                onSelectedChange(if (checked) banks.map { it.id }.toSet() else emptySet())
                            }
                        )
                        Text("全选")
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        banks.forEach { bank ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .shirohaNoRippleClickable {
                                        onSelectedChange(
                                            if (bank.id in selectedBankIds) selectedBankIds - bank.id else selectedBankIds + bank.id
                                        )
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = bank.id in selectedBankIds,
                                    onCheckedChange = { checked ->
                                        onSelectedChange(if (checked) selectedBankIds + bank.id else selectedBankIds - bank.id)
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = bank.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${bank.questions.size} 题",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onExport, enabled = selectedBankIds.isNotEmpty()) { Text("导出选中") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun AppearancePreferenceScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val darkTheme = QuizRepository.darkThemeEnabled

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Xl)
    ) {
        ShirohaHeader(
            kicker = "Appearance",
            title = "外观偏好",
            subtitle = "管理主题、动画、插画和阅读显示。"
        )

        SettingsGroup(
            title = "外观",
            footer = "图标切换可能因桌面缓存延迟生效。"
        ) {
            SettingsSegmentedItem(
                title = "主题",
                subtitle = "跟随系统之外，也可手动固定深浅色。",
                options = listOf("浅色", "深色"),
                selectedIndex = if (darkTheme) 1 else 0,
                onSelected = { index -> QuizRepository.setDarkThemeEnabled(context, index == 1) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "卡片动画",
                subtitle = "卡片淡入上移；设备卡顿时可关闭。",
                checked = QuizRepository.cardAnimationEnabled,
                onCheckedChange = { enabled -> QuizRepository.setCardAnimationEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "Shiroha 模式",
                subtitle = "显示开屏图、页面插画和 Shiroha 图标。",
                checked = QuizRepository.shirohaModeEnabled,
                onCheckedChange = { enabled -> QuizRepository.setShirohaModeEnabled(context, enabled) }
            )
            if (QuizRepository.shirohaModeEnabled) {
                SettingsItemDivider()
                SettingsSwitchItem(
                    title = "启动开屏图",
                    subtitle = "下次启动时显示学习主题开屏图。",
                    checked = QuizRepository.startupSplashEnabled,
                    onCheckedChange = { enabled -> QuizRepository.setStartupSplashEnabled(context, enabled) }
                )
            }
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "平板侧边导航",
                subtitle = "宽屏设备将底部导航移至左侧。",
                checked = QuizRepository.tabletSideNavigationEnabled,
                onCheckedChange = { enabled -> QuizRepository.setTabletSideNavigationEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "手机批注入口",
                subtitle = "平板默认显示批注入口；手机需要时可手动开启。",
                checked = QuizRepository.phoneInkAnnotationsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPhoneInkAnnotationsEnabled(context, enabled) }
            )
        }

        SettingsGroup(
            title = "阅读显示",
            footer = "HTML 渲染策略只影响不带公式的富文本题干与解析；含公式的题目始终用公式引擎渲染。"
        ) {
            SettingsSegmentedItem(
                title = "HTML 渲染策略",
                subtitle = HtmlRenderPolicy.entries.joinToString(" / ") { it.label } + "：" +
                    QuizRepository.htmlRenderPolicy.summary,
                options = HtmlRenderPolicy.entries.map { it.label },
                selectedIndex = HtmlRenderPolicy.entries.indexOf(QuizRepository.htmlRenderPolicy),
                onSelected = { index ->
                    QuizRepository.setHtmlRenderPolicy(context, HtmlRenderPolicy.entries[index])
                }
            )
            SettingsItemDivider()
            SettingsSegmentedItem(
                title = "题干字号",
                subtitle = "调整练习和考试的题干大小。",
                options = FONT_SIZE_LABELS,
                selectedIndex = fontSizeIndex(QuizRepository.questionFontSizeMode),
                onSelected = { index -> QuizRepository.setQuestionFontSizeMode(context, FONT_SIZE_MODES[index]) }
            )
            SettingsItemDivider()
            SettingsSegmentedItem(
                title = "选项字号",
                subtitle = "调整练习和考试的选项大小。",
                options = FONT_SIZE_LABELS,
                selectedIndex = fontSizeIndex(QuizRepository.optionFontSizeMode),
                onSelected = { index -> QuizRepository.setOptionFontSizeMode(context, FONT_SIZE_MODES[index]) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "紧凑选项模式",
                subtitle = "减少选项背景和间距，适合长题。",
                checked = QuizRepository.compactOptionsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setCompactOptionsEnabled(context, enabled) }
            )
        }

        BackToSettingsButton(onBack = onBack)
    }
}

private val FONT_SIZE_MODES = listOf("small", "standard", "large")
private val FONT_SIZE_LABELS = listOf("小", "标准", "大")

private fun fontSizeIndex(mode: String): Int = FONT_SIZE_MODES.indexOf(mode).takeIf { it >= 0 } ?: 1

@Composable
fun WrongBookPreferenceScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Xl)
    ) {
        ShirohaHeader(
            kicker = "Wrong Book",
            title = "错题本",
            subtitle = "管理错题收录、掌握和智能复习。"
        )

        SettingsGroup(
            title = "收录与掌握规则",
            footer = "练习、考试和错题复习中答错的题自动收录；连续答对 2 次标记为已掌握，再次答错回到未掌握。背题不计入，斩题不等于已掌握。"
        ) {
            SettingsSwitchItem(
                title = "错题练习高级设置",
                subtitle = "开启后可筛选题型和题量；关闭后默认练习当前范围内全部可用错题。",
                checked = QuizRepository.wrongBookAdvancedReviewSettingsEnabled,
                onCheckedChange = { enabled ->
                    QuizRepository.setWrongBookAdvancedReviewSettingsEnabled(context, enabled)
                }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "记住错题本状态",
                subtitle = "下次进入时恢复上次选择的范围、掌握筛选、题型、题量和排序。",
                checked = QuizRepository.rememberWrongBookStateEnabled,
                onCheckedChange = { enabled ->
                    QuizRepository.setRememberWrongBookStateEnabled(context, enabled)
                }
            )
        }

        SettingsGroup(
            title = "智能复习",
            footer = "根据答题表现安排今日复习：未掌握题更频繁，已掌握题逐步延长间隔；再次答错会回到未掌握。首页待复习数量与错题本同步。"
        ) {
            SettingsSwitchItem(
                title = "启用错题智能复习",
                subtitle = "显示今日复习入口，并同步首页待复习数量。",
                checked = QuizRepository.wrongBookSmartReviewEnabled,
                onCheckedChange = { enabled -> QuizRepository.setWrongBookSmartReviewEnabled(context, enabled) }
            )
        }

        BackToSettingsButton(onBack = onBack)
    }
}

/** FSRS 参数校准所需的最少复习日志条数。 */
private const val FSRS_OPTIMIZE_MIN_SAMPLES = 100

@Composable
fun PracticePreferenceScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var showDefaultBatchSizeDialog by remember { mutableStateOf(false) }
    var defaultBatchSizeText by remember(QuizRepository.preferredPracticeBatchCustomSize) {
        mutableStateOf(QuizRepository.preferredPracticeBatchCustomSize.coerceAtLeast(1).toString())
    }
    val batchMode = QuizRepository.preferredPracticeBatchSizeMode
    var showFsrsOptimizeDialog by remember { mutableStateOf(false) }
    // Room 不允许主线程查询，这里用 IO 线程取一次样本数
    val reviewLogCount by produceState(0, Unit) {
        value = withContext(Dispatchers.IO) { QuizRepository.reviewLogCount() }
    }

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Xl)
    ) {
        ShirohaHeader(
            kicker = "Practice",
            title = "刷题偏好",
            subtitle = "分别管理综合交互、练习方式与考试体验。"
        )

        SettingsGroup(title = "综合体验") {
            SettingsSwitchItem(
                title = "启用滑动切题",
                subtitle = "练习和考试中左滑下一题，右滑上一题。",
                checked = QuizRepository.swipeNavigationEnabled,
                onCheckedChange = { enabled -> QuizRepository.setSwipeNavigationEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "读屏辅助优化",
                subtitle = "为 TalkBack 等屏幕阅读器优化选项状态、答题结果和切题提示。",
                checked = QuizRepository.screenReaderAssistEnabled,
                onCheckedChange = { enabled -> QuizRepository.setScreenReaderAssistEnabled(context, enabled) }
            )
        }

        SettingsGroup(
            title = "练习方式",
            footer = "批量做题按组提交，每组题数可固定或自定义。"
        ) {
            SettingsSwitchItem(
                title = "记住上次练习设置",
                subtitle = "恢复上次题量、题型、组题和答题方式。",
                checked = QuizRepository.rememberPracticeSettingsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setRememberPracticeSettingsEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "随机练习优先未做题",
                subtitle = "随机组题时优先抽取尚未练习过的题；数量不足时再从已做题中随机补足。",
                checked = QuizRepository.practicePreferUnseenEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticePreferUnseenEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "练习页答题方式切换",
                subtitle = "练习页显示答题方式和每组题数设置。",
                checked = QuizRepository.practiceInlineAnswerSettingsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeInlineAnswerSettingsEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSegmentedItem(
                title = "默认答题方式",
                options = listOf("即时反馈", "批量做题"),
                selectedIndex = if (QuizRepository.preferredPracticeMode == QuizRepository.PRACTICE_MODE_BATCH) 1 else 0,
                onSelected = { index ->
                    QuizRepository.setPreferredPracticeMode(
                        context,
                        if (index == 1) QuizRepository.PRACTICE_MODE_BATCH else QuizRepository.PRACTICE_MODE_INSTANT
                    )
                }
            )
            SettingsItemDivider()
            SettingsSegmentedItem(
                title = "默认每组题数",
                subtitle = "自定义可直接输入 1-999。",
                options = listOf("10", "20", "自定义"),
                selectedIndex = when (batchMode) {
                    "10" -> 0
                    "20" -> 1
                    else -> 2
                },
                onSelected = { index ->
                    when (index) {
                        0 -> QuizRepository.setPreferredPracticeBatchSize(context, "10")
                        1 -> QuizRepository.setPreferredPracticeBatchSize(context, "20")
                        else -> {
                            defaultBatchSizeText =
                                QuizRepository.preferredPracticeBatchCustomSize.coerceAtLeast(1).toString()
                            showDefaultBatchSizeDialog = true
                        }
                    }
                }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "练习打乱选项",
                subtitle = "只打乱选项内容，字母和原始答案不变。",
                checked = QuizRepository.practiceOptionShuffleEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeOptionShuffleEnabled(context, enabled) }
            )
        }

        SettingsGroup(title = "练习交互") {
            SettingsSwitchItem(
                title = "选择后立即判题",
                subtitle = "仅即时练习：单选、判断选后立即判题。",
                checked = QuizRepository.practiceAutoSubmitEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeAutoSubmitEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "答对后自动下一题",
                subtitle = "即时练习答对自动切题，答错停留。",
                checked = QuizRepository.practiceAutoNextEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeAutoNextEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "批量做题自动切题",
                subtitle = "单选、判断选后进入本组下一题，不判题、不提交。",
                checked = QuizRepository.practiceBatchAutoNextEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeBatchAutoNextEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "限制练习下一题",
                subtitle = "提交答案或查看解析后才能切题。",
                checked = QuizRepository.practiceNextRequiresResult,
                onCheckedChange = { enabled -> QuizRepository.setPracticeNextRequiresResult(context, enabled) }
            )
        }

        SettingsGroup(title = "练习辅助") {
            SettingsSwitchItem(
                title = "背题模式",
                subtitle = "直接显示答案与解析，不提交、不计成绩或错题。",
                checked = QuizRepository.practiceReciteModeEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeReciteModeEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "斩题功能",
                subtitle = "显示斩题按钮，将已掌握题移出后续练习。",
                checked = QuizRepository.practiceSlashEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeSlashEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "题目快速编辑",
                subtitle = "练习时可直接编辑当前题目。",
                checked = QuizRepository.practiceQuickEditEnabled,
                onCheckedChange = { enabled -> QuizRepository.setPracticeQuickEditEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "无答案题使用 AI 临时参考",
                subtitle = "缺答案时提交后临时请求 AI 判题参考，不写回题库；可能耗时并消耗接口额度。",
                checked = QuizRepository.aiMissingAnswerReferenceEnabled,
                onCheckedChange = { enabled -> QuizRepository.setAiMissingAnswerReferenceEnabled(context, enabled) }
            )
        }

        SettingsGroup(
            title = "记忆算法（FSRS）",
            footer = "目标保留率越高，复习间隔越短、复习次数越多；改动只影响之后的调度。"
        ) {
            SettingsSliderItem(
                title = "目标保留率",
                subtitle = "默认 90%，可在 70% - 97% 之间调整。",
                value = (QuizRepository.fsrsDesiredRetention * 100).toFloat(),
                valueRange = 70f..97f,
                steps = 26,
                valueText = "${(QuizRepository.fsrsDesiredRetention * 100).toInt()}%",
                onValueChange = { value ->
                    QuizRepository.setFsrsDesiredRetention(context, value.toDouble() / 100.0)
                }
            )
            SettingsItemDivider()
            val enoughSamples = reviewLogCount >= 100
            SettingsItem(
                title = "根据复习记录优化参数",
                subtitle = if (enoughSamples) {
                    "已有 $reviewLogCount 条复习日志，可以开始校准。"
                } else {
                    "已有 $reviewLogCount / 100 条复习日志，攒够 100 条后可校准。"
                },
                icon = Icons.Rounded.Tune,
                showChevron = true,
                enabled = true,
                onClick = { showFsrsOptimizeDialog = true }
            )
        }

        SettingsGroup(title = "考试体验") {
            SettingsSwitchItem(
                title = "记住上次考试设置",
                subtitle = "恢复上次题量、时长和组题方式。",
                checked = QuizRepository.rememberExamSettingsEnabled,
                onCheckedChange = { enabled -> QuizRepository.setRememberExamSettingsEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "考试打乱选项",
                subtitle = "只打乱选项内容，字母、答案和记录不变。",
                checked = QuizRepository.examOptionShuffleEnabled,
                onCheckedChange = { enabled -> QuizRepository.setExamOptionShuffleEnabled(context, enabled) }
            )
            SettingsItemDivider()
            SettingsSwitchItem(
                title = "考试自动切题",
                subtitle = "单选、判断选后进入下一题；最后一题不会自动交卷。",
                checked = QuizRepository.examAutoNextEnabled,
                onCheckedChange = { enabled -> QuizRepository.setExamAutoNextEnabled(context, enabled) }
            )
        }

        BackToSettingsButton(onBack = onBack)
    }

    if (showFsrsOptimizeDialog) {
        val logCount = reviewLogCount
        val ready = logCount >= FSRS_OPTIMIZE_MIN_SAMPLES
        AlertDialog(
            onDismissRequest = { showFsrsOptimizeDialog = false },
            title = { Text("FSRS 参数校准") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (ready) {
                            "当前有 $logCount 条复习日志，满足校准所需的 $FSRS_OPTIMIZE_MIN_SAMPLES 条。"
                        } else {
                            "当前只有 $logCount 条复习日志，需要至少 $FSRS_OPTIMIZE_MIN_SAMPLES 条才开始校准。"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "校准会基于历史评分重估 FSRS 的 21 个权重，让间隔预测更贴近你的实际记忆。" +
                            "本版仅完成样本采集与入口，权重拟合仍在开发中（TODO：接入 FSRS 优化器后写回 FsrsAdapter）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showFsrsOptimizeDialog = false }) { Text("知道了") }
            }
        )
    }

    if (showDefaultBatchSizeDialog) {
        AlertDialog(
            onDismissRequest = { showDefaultBatchSizeDialog = false },
            title = { Text("自定义默认每组题数") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "请输入批量做题默认每组题数。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = defaultBatchSizeText,
                        onValueChange = { value -> defaultBatchSizeText = value.filter { it.isDigit() }.take(3) },
                        singleLine = true,
                        label = { Text("每组题数") }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val count = defaultBatchSizeText.toIntOrNull()?.coerceAtLeast(1) ?: 10
                        QuizRepository.setPreferredPracticeBatchSize(context, "custom", count)
                        showDefaultBatchSizeDialog = false
                    }
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showDefaultBatchSizeDialog = false }) { Text("取消") } }
        )
    }
}
@Composable
fun AiSettingsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
    ) {
        ShirohaHeader(
            kicker = "AI",
            title = "AI 设置",
            subtitle = "配置接口及导入、题目页的 AI 辅助功能"
        )

        AiSettingsPanel(context = context)

        BackToSettingsButton(onBack = onBack)
    }
}


@Composable
private fun AiSettingsPanel(context: Context) {
    var provider by remember { mutableStateOf(QuizRepository.aiProvider) }
    var apiBaseUrl by remember {
        mutableStateOf(QuizRepository.aiApiBaseUrl.ifBlank { aiProviderPreset(QuizRepository.aiProvider)?.apiBaseUrl.orEmpty() })
    }
    var apiKey by remember { mutableStateOf(QuizRepository.aiApiKey) }
    var modelName by remember {
        mutableStateOf(QuizRepository.aiModelName.ifBlank { aiProviderPreset(QuizRepository.aiProvider)?.modelName.orEmpty() })
    }
    var maxQuestions by remember { mutableStateOf(QuizRepository.aiMaxQuestions.toString()) }
    var timeoutSeconds by remember { mutableStateOf(QuizRepository.aiTimeoutSeconds.toString()) }
    var refactorMaxChars by remember { mutableStateOf(QuizRepository.aiRefactorMaxChars.toString()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var limitStatusText by remember { mutableStateOf<String?>(null) }
    var statusWarning by remember { mutableStateOf(false) }
    var isTestingConnection by remember { mutableStateOf(false) }
    var showClearAiConfigConfirm by remember { mutableStateOf(false) }
    val aiScope = rememberCoroutineScope()
    LaunchedEffect(QuizRepository.aiCredentialWarning) {
        QuizRepository.aiCredentialWarning?.let { statusText = it; statusWarning = true }
    }

    if (showClearAiConfigConfirm) {
        ShirohaDangerConfirmDialog(
            title = "确认清除 AI 配置？",
            message = "这会清除 API 地址、API Key 和模型名称，并关闭所有 AI 功能。之后需重新配置才能继续使用。",
            confirmText = "确认清除",
            onDismiss = { showClearAiConfigConfirm = false },
            onConfirm = {
                val cleared = QuizRepository.clearAiConfig(context)
                if (cleared) {
                    apiBaseUrl = ""
                    apiKey = ""
                    modelName = ""
                }
                statusText = QuizRepository.aiCredentialWarning ?: if (cleared) "AI 配置已清除。" else "AI 配置清除失败。"
                statusWarning = true
                showClearAiConfigConfirm = false
            }
        )
    }

    GlassCard {
        Text(
            text = "接口配置",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        AiProviderChoiceRow(
            selectedProvider = provider,
            onProviderChange = { selected ->
                provider = selected
                aiProviderPreset(selected)?.let { preset ->
                    if (shouldReplaceAiEndpoint(apiBaseUrl)) apiBaseUrl = preset.apiBaseUrl
                    if (shouldReplaceAiModel(modelName)) modelName = preset.modelName
                    statusText = "已切换到 $selected，并填入推荐地址和模型；如使用代理或兼容服务，可继续手动修改。"
                    statusWarning = false
                } ?: run {
                    statusText = "已切换到自定义接口，请按服务商要求填写 API 地址和模型名称。"
                    statusWarning = false
                }
            }
        )
        aiProviderPreset(provider)?.let { preset ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = preset.hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = apiBaseUrl,
            onValueChange = { apiBaseUrl = it },
            label = { Text("API 地址") },
            placeholder = { Text("https://api.example.com/v1") },
            supportingText = { Text("支持 HTTP 回环 / 内网模型；HTTP 明文传输，请仅在可信网络使用。手机的 127.0.0.1 指向手机自身。") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key（HTTP 内网模型可留空）") },
            placeholder = { Text("sk-...") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = modelName,
            onValueChange = { modelName = it },
            label = { Text("模型名称") },
            placeholder = { Text("deepseek-chat / gpt-4o-mini / 自定义模型") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(ShirohaSpacing.Sm)) {
            TextButton(
                onClick = {
                    val saved = QuizRepository.setAiInterfaceConfig(
                        context = context,
                        provider = provider,
                        apiBaseUrl = apiBaseUrl,
                        apiKey = apiKey,
                        modelName = modelName
                    )
                    statusText = QuizRepository.aiCredentialWarning ?: if (saved) "AI 接口配置已保存。" else "AI 接口配置保存失败。"
                    statusWarning = !saved || QuizRepository.aiCredentialWarning != null
                }
            ) {
                Text("保存配置")
            }
            TextButton(
                enabled = !isTestingConnection,
                onClick = {
                    if (apiBaseUrl.isBlank() || modelName.isBlank()) {
                        statusText = "请先填写 API 地址和模型名称。"
                        statusWarning = true
                        return@TextButton
                    }
                    isTestingConnection = true
                    statusText = "正在测试 AI 接口连接……"
                    statusWarning = false
                    aiScope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                ShirohaAiClient.testConnection(
                                    apiBaseUrl = apiBaseUrl,
                                    apiKey = apiKey,
                                    modelName = modelName,
                                    timeoutSeconds = timeoutSeconds.toIntOrNull() ?: QuizRepository.aiTimeoutSeconds
                                )
                            }
                        }
                        result.onSuccess { message ->
                            statusText = message.ifBlank { "AI 接口连接成功。" }
                            statusWarning = false
                        }.onFailure { error ->
                            statusText = "AI 接口连接失败：${error.message ?: "请检查配置"}"
                            statusWarning = true
                        }
                        isTestingConnection = false
                    }
                }
            ) {
                Text(if (isTestingConnection) "测试中" else "测试连接")
            }
            TextButton(
                onClick = { showClearAiConfigConfirm = true }
            ) {
                Text("清除配置")
            }
        }

        statusText?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = if (statusWarning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "AI 辅助功能",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用 AI 重构",
            desc = "导入结果出现题量或切题异常时，先清洗原文并重新解析，必要时采用 AI 重构结果。",
            checked = QuizRepository.aiRefactorEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiRefactorEnabled(context, enabled) }
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用 AI 核对",
            desc = "检查导入结果的题型、答案、选项和解析，只生成核对提示与建议。",
            checked = QuizRepository.aiReviewEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiReviewEnabled(context, enabled) }
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用导入页 AI 解析",
            desc = "为缺少或过短的解析生成内容，并写入导入页待核对结果。",
            checked = QuizRepository.aiAnalysisEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiAnalysisEnabled(context, enabled) }
        )
        Spacer(Modifier.height(10.dp))
        PreferenceSwitchRow(
            title = "启用题目页 AI 分析",
            desc = "答题结果显示后或背题模式中，可补解析、连续追问，并由用户确认后保存解析。",
            checked = QuizRepository.aiSingleQuestionAnalysisEnabled,
            onCheckedChange = { enabled -> QuizRepository.setAiSingleQuestionAnalysisEnabled(context, enabled) }
        )

        Spacer(Modifier.height(16.dp))
        Text(
            text = "处理限制与提示",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(ShirohaSpacing.Sm)) {
            OutlinedTextField(
                value = maxQuestions,
                onValueChange = { value -> maxQuestions = value.filter { it.isDigit() }.take(3) },
                label = { Text("每批请求题数") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = timeoutSeconds,
                onValueChange = { value -> timeoutSeconds = value.filter { it.isDigit() }.take(3) },
                label = { Text("超时秒数") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = refactorMaxChars,
            onValueChange = { value -> refactorMaxChars = value.filter { it.isDigit() }.take(5) },
            label = { Text("重构原文上限") },
            placeholder = { Text("30000") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "可设置范围：AI核对每批 5–100 题；AI补解析为避免长文本截断，每批最多10题。导入页可另外选择本次总处理量，由软件自动分批。超时 15–180 秒，重构原文上限 5000–80000 字。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        TextButton(
            onClick = {
                QuizRepository.setAiProcessingLimits(
                    context = context,
                    maxQuestions = maxQuestions.toIntOrNull() ?: QuizRepository.aiMaxQuestions,
                    timeoutSeconds = timeoutSeconds.toIntOrNull() ?: QuizRepository.aiTimeoutSeconds
                )
                QuizRepository.setAiRefactorMaxChars(
                    context = context,
                    maxChars = refactorMaxChars.toIntOrNull() ?: QuizRepository.aiRefactorMaxChars
                )
                maxQuestions = QuizRepository.aiMaxQuestions.toString()
                timeoutSeconds = QuizRepository.aiTimeoutSeconds.toString()
                refactorMaxChars = QuizRepository.aiRefactorMaxChars.toString()
                limitStatusText = "处理限制已保存：AI核对每批 ${QuizRepository.aiMaxQuestions} 题，AI补解析每批最多 ${QuizRepository.aiMaxQuestions.coerceAtMost(10)} 题，超时 ${QuizRepository.aiTimeoutSeconds} 秒，重构原文上限 ${QuizRepository.aiRefactorMaxChars} 字。"
            }
        ) {
            Text("保存处理限制")
        }
        limitStatusText?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(8.dp))
        NoticeCard(
            text = "AI 功能会消耗接口额度。AI 重构会先清洗原文并重新本地解析，必要时采用 AI 重构结果；未超过上限的原文可能整体发送给所配置的 AI 服务。AI 核对和 AI 补解析会在导入页选择范围与总量，并自动分批处理。所有结果都应人工检查后再保存题库。",
            warning = false
        )
    }
}

@Composable
private fun AiProviderChoiceRow(
    selectedProvider: String,
    onProviderChange: (String) -> Unit
) {
    val providers = listOf("DeepSeek", "OpenAI 兼容", "自定义接口")
    Column(verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Sm)) {
        Row(horizontalArrangement = Arrangement.spacedBy(ShirohaSpacing.Sm)) {
            providers.take(2).forEach { provider ->
                ThemeChoiceTile(
                    icon = Icons.Rounded.AutoAwesome,
                    title = provider,
                    selected = selectedProvider == provider,
                    modifier = Modifier.weight(1f),
                    onClick = { onProviderChange(provider) }
                )
            }
        }
        ThemeChoiceTile(
            icon = Icons.Rounded.Settings,
            title = providers.last(),
            selected = selectedProvider == providers.last(),
            modifier = Modifier.fillMaxWidth(),
            onClick = { onProviderChange(providers.last()) }
        )
    }
}

private data class AiProviderPreset(
    val apiBaseUrl: String,
    val modelName: String,
    val hint: String
)

private fun aiProviderPreset(provider: String): AiProviderPreset? = when (provider) {
    "DeepSeek" -> AiProviderPreset(
        apiBaseUrl = "https://api.deepseek.com",
        modelName = "deepseek-chat",
        hint = "DeepSeek 推荐地址：https://api.deepseek.com；默认模型：deepseek-chat。"
    )
    "OpenAI 兼容" -> AiProviderPreset(
        apiBaseUrl = "https://api.openai.com/v1",
        modelName = "gpt-4o-mini",
        hint = "OpenAI 兼容接口通常填写到 /v1，程序会自动拼接 /chat/completions。"
    )
    else -> null
}

private fun shouldReplaceAiEndpoint(value: String): Boolean {
    val clean = value.trim().trimEnd('/')
    return clean.isBlank() || clean in setOf(
        "https://api.example.com/v1",
        "https://api.deepseek.com",
        "https://api.deepseek.com/v1",
        "https://api.openai.com/v1"
    )
}

private fun shouldReplaceAiModel(value: String): Boolean {
    val clean = value.trim()
    return clean.isBlank() || clean in setOf("deepseek-chat", "gpt-4o-mini")
}


@Composable
private fun ThemeChoiceRow(
    darkThemeEnabled: Boolean,
    onThemeChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ShirohaSpacing.Sm)
    ) {
        ThemeChoiceTile(
            icon = Icons.Rounded.LightMode,
            title = "浅色模式",
            selected = !darkThemeEnabled,
            modifier = Modifier.weight(1f),
            onClick = { onThemeChange(false) }
        )
        ThemeChoiceTile(
            icon = Icons.Rounded.DarkMode,
            title = "暗夜模式",
            selected = darkThemeEnabled,
            modifier = Modifier.weight(1f),
            onClick = { onThemeChange(true) }
        )
    }
}

@Composable
private fun ThemeChoiceTile(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.shirohaNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(ShirohaRadius.Md),
        color = if (selected) ShirohaColors.BrandPrimarySoft else ShirohaColors.CardWhite78,
        border = BorderStroke(ShirohaDimens.Hairline, if (selected) ShirohaColors.LineSelected else ShirohaColors.LineSoft)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


@Composable
private fun PreferenceInfoRow(
    icon: ImageVector,
    title: String,
    desc: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(26.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PreferenceSwitchRow(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .shirohaNoRippleClickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Settings,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(26.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun BackToSettingsButton(
    onBack: () -> Unit
) {
    ActionPillButton(
        icon = Icons.AutoMirrored.Rounded.ArrowBack,
        text = "返回设置",
        primary = false,
        modifier = Modifier.height(42.dp),
        onClick = onBack
    )
}

private fun readBytesFromUri(context: Context, uri: Uri): ByteArray? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }.getOrNull()
}

private data class BackupFileSizeCheck(
    val warnMessage: String? = null,
    val blockMessage: String? = null
)

private const val BACKUP_JSON_WARN_BYTES = 30L * 1024L * 1024L
private const val BACKUP_JSON_STRONG_WARN_BYTES = 80L * 1024L * 1024L
private const val BACKUP_FILE_BLOCK_BYTES = 150L * 1024L * 1024L

private fun checkBackupFileSize(context: Context, uri: Uri, fileName: String): BackupFileSizeCheck {
    val size = queryFileSize(context, uri) ?: return BackupFileSizeCheck()
    val isZip = isZipBackupFile(context, uri, fileName)
    val sizeText = formatBackupFileSize(size)
    if (size > BACKUP_FILE_BLOCK_BYTES) {
        val typeText = if (isZip) "ZIP 备份" else "JSON 备份"
        return BackupFileSizeCheck(
            blockMessage = "$typeText 文件过大：$fileName（约 $sizeText）。为避免导入时内存不足，本次未读取文件；建议拆分题库、减少图片，或改用更轻量的题库导出。"
        )
    }
    if (!isZip && size > BACKUP_JSON_STRONG_WARN_BYTES) {
        return BackupFileSizeCheck(
            warnMessage = "完整 JSON 备份较大：$fileName（约 $sizeText），会继续尝试导入，但包含大量图片、错题或记录时可能耗时较长。"
        )
    }
    if (size > BACKUP_JSON_WARN_BYTES) {
        val typeText = if (isZip) "备份文件" else "完整 JSON 备份"
        return BackupFileSizeCheck(
            warnMessage = "$typeText 较大：$fileName（约 $sizeText），导入可能需要等待一段时间。"
        )
    }
    return BackupFileSizeCheck()
}

private fun isZipBackupFile(context: Context, uri: Uri, fileName: String): Boolean {
    val lowerName = fileName.lowercase(Locale.ROOT)
    val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT)
    return lowerName.endsWith(".zip") || "zip" in mime
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
    cursor?.use {
        val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && it.moveToFirst()) {
            val name = it.getString(index)
            if (!name.isNullOrBlank()) return name
        }
    }
    return uri.lastPathSegment ?: "未命名文件"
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

private fun formatBackupFileSize(bytes: Long): String {
    val mb = bytes.toDouble() / 1024.0 / 1024.0
    return if (mb >= 10.0) {
        String.format(Locale.ROOT, "%.0f MB", mb)
    } else {
        String.format(Locale.ROOT, "%.1f MB", mb)
    }
}

private fun writeBytesToUri(context: Context, uri: Uri, bytes: ByteArray): Boolean {
    return runCatching {
        context.contentResolver.openOutputStream(uri)?.use { output ->
            output.write(bytes)
            output.flush()
        } ?: return false
        true
    }.getOrDefault(false)
}

private fun backupTimeStamp(): String {
    return SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
}
