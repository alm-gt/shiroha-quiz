package com.yiqiu.shirohaquiz.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.logging.LogEntry
import com.yiqiu.shirohaquiz.core.logging.LogLevel
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.ui.components.SettingsGroup
import com.yiqiu.shirohaquiz.ui.components.SettingsItem
import com.yiqiu.shirohaquiz.ui.components.SettingsItemDivider
import androidx.activity.compose.BackHandler
import com.yiqiu.shirohaquiz.ui.components.ShirohaHeader
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 运行日志页（Round 12.1）。
 *
 * 目的是「出问题能自己查到原因」，所以默认只显示最近 300 条、按级别与关键词过滤，
 * 而不是把所有文件一次铺满——几十万行日志在手机上既看不动也复制不走。
 */
@Composable
fun LogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var level by remember { mutableStateOf<LogLevel?>(null) }
    var keyword by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var crashReport by remember { mutableStateOf(AppLog.lastCrash(context)) }
    BackHandler(enabled = true) { onBack() }

    fun reload() {
        entries = AppLog.entries(context, level, keyword, LOG_PAGE_LIMIT)
    }

    LaunchedEffect(level, keyword) {
        entries = withContext(Dispatchers.IO) { AppLog.entries(context, level, keyword, LOG_PAGE_LIMIT) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = ShirohaSpacing.Xl,
            top = ShirohaSpacing.Sm,
            end = ShirohaSpacing.Xl,
            bottom = ShirohaSpacing.Xxl
        ),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Md)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Sm)) {
                TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("返回设置")
                }
                ShirohaHeader(
                    kicker = "Logs",
                    title = "运行日志",
                    subtitle = "本地日志已脱敏，可直接导出分享用于排查。"
                )
            }
        }

        crashReport?.let { report ->
            item {
                SettingsGroup(title = "上次异常退出", footer = "报告已同时写入当天日志文件。") {
                    SettingsItem(
                        title = "查看崩溃报告",
                        subtitle = report.lineSequence().firstOrNull { it.contains("设备：") }?.trim()
                            ?: "上次运行发生未捕获异常",
                        icon = Icons.Rounded.Refresh,
                        showChevron = false,
                        onClick = {
                            statusText = report.take(4000)
                            AppLog.clearLastCrash(context)
                            crashReport = null
                        }
                    )
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("关键词（大小写不敏感）") },
                    textStyle = MaterialTheme.typography.bodyMedium
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LevelChip("全部", level == null) { level = null }
                    LevelChip("错误", level == LogLevel.ERROR) { level = LogLevel.ERROR }
                    LevelChip("警告", level == LogLevel.WARN) { level = LogLevel.WARN }
                    LevelChip("信息", level == LogLevel.INFO) { level = LogLevel.INFO }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (entries.isEmpty()) "没有匹配的日志" else "共 ${entries.size} 条（最多 $LOG_PAGE_LIMIT 条）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { reload() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("刷新")
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = {
                        val text = AppLog.snapshotText(context)
                        if (text.isBlank()) {
                            statusText = "当前没有可复制的日志。"
                        } else {
                            copyToClipboard(context, text)
                            statusText = "已复制 ${text.length} 个字符到剪贴板。"
                        }
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("复制全部")
                    }
                    TextButton(onClick = {
                        scope.launch {
                            val cleared = withContext(Dispatchers.IO) {
                                runCatching { AppLog.clear(context) }
                            }
                            statusText = if (cleared.isSuccess) "已清空本地日志文件。" else "清空失败：${cleared.exceptionOrNull()?.message}"
                            reload()
                        }
                    }) {
                        Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("清空")
                    }
                    TextButton(onClick = {
                        scope.launch {
                            val outcome = withContext(Dispatchers.IO) {
                                exportOrShare(context)
                            }
                            statusText = outcome
                        }
                    }) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("导出到工作区")
                    }
                    TextButton(onClick = {
                        val text = AppLog.rawText(context)
                        if (text.isBlank()) {
                            statusText = "当前没有可分享的日志。"
                        } else {
                            shareText(context, "Shiroha Quiz 运行日志", text)
                        }
                    }) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("系统分享")
                    }
                }
                statusText?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (entries.isEmpty()) {
            item {
                Text(
                    text = "还没有日志。到「数据管理 → 运行日志」再打开一次，或先触发一次导入/识别。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(entries, key = { it.time + it.raw.hashCode() }) { entry ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${entry.time}  ${entry.level.code}/${entry.tag}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = levelColor(entry.level),
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = entry.raw.substringAfter(": ", entry.message),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

private const val LOG_PAGE_LIMIT = 300

@Composable
private fun LevelChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
private fun levelColor(level: LogLevel) = when (level) {
    LogLevel.ERROR -> MaterialTheme.colorScheme.error
    LogLevel.WARN -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

private fun copyToClipboard(context: Context, text: String) {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    manager.setPrimaryClip(ClipData.newPlainText("shiroha-logs", text))
}

private fun shareText(context: Context, subject: String, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(
            Intent.createChooser(intent, "分享日志").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * 导出到工作区 `logs/`；没有工作区就退回系统分享。
 * 两种情况都返回一句可读结论，界面不需要知道分支细节。
 */
private fun exportOrShare(context: Context): String {
    val fs = runCatching { VaultWorkspace.workspaceFs(context) }.getOrNull()
    if (fs == null) {
        val text = AppLog.rawText(context)
        if (text.isNotBlank()) shareText(context, "Shiroha Quiz 运行日志", text)
        return "未设置工作区，已改为系统分享；设置工作区后可导出到 logs/。"
    }
    return runCatching { AppLog.exportToWorkspace(context, fs) }.fold(
        onSuccess = { "已导出到工作区 $it。" },
        onFailure = { "导出失败：${it.message ?: "未知错误"}" }
    )
}

/** 供报告与调试使用的时间戳格式；与日志文件名一致。 */
internal fun logStamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
