package com.yiqiu.shirohaquiz.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.BuildConfig
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.components.SettingsGroup
import com.yiqiu.shirohaquiz.ui.components.SettingsItem
import com.yiqiu.shirohaquiz.ui.components.SettingsItemDivider
import com.yiqiu.shirohaquiz.ui.components.ShirohaHeader
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing
import java.util.Calendar

/**
 * 首页（Round 3 扁平化）。
 *
 * 视觉语言与「我的」页一致：无边框、无卡片壳，只用标题、留白与
 * [SettingsGroup] 分组列表承载入口。数据区用大号数字直接铺在背景上。
 */
@Composable
fun HomeScreen(
    onGoImport: () -> Unit,
    onGoPractice: () -> Unit,
    onGoExam: () -> Unit,
    onOpenBankList: () -> Unit,
    onOpenBankDetail: (String) -> Unit,
    onOpenWrongBook: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecords: () -> Unit
) {
    val bankCount = QuizRepository.banks.size
    val practiceScopeTitle = if (QuizRepository.isGroupPracticeScope()) "当前练习范围" else "当前题库"
    val practiceScopeName = QuizRepository.currentPracticeScopeLabel()
    val practiceScopeSummary = QuizRepository.currentPracticeScopeSummary()
    val todayPracticeCount = QuizRepository.studyRecords
        .filter { record ->
            record.source in listOf("练习", "错题练习", "今日复习", "收藏练习") && isToday(record.timestamp)
        }
        .sumOf { record -> record.total }
    val smartReviewEnabled = QuizRepository.wrongBookSmartReviewEnabled
    val pendingReviewCount = if (smartReviewEnabled) {
        QuizRepository.todayWrongBookSmartReviewCount()
    } else {
        QuizRepository.wrongBookActiveCount()
    }
    val pendingReviewTitle = if (smartReviewEnabled) "今日待复习" else "待复习"
    val wrongCount = QuizRepository.wrongBookEntriesForCurrentScope().size
    val favoriteCount = QuizRepository.favoriteQuestions.size
    val recordCount = QuizRepository.studyRecords.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = ShirohaSpacing.Xl,
                top = ShirohaSpacing.Sm,
                end = ShirohaSpacing.Xl,
                bottom = ShirohaSpacing.Xxl
            ),
        verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Lg)
    ) {
        ShirohaHeader(
            kicker = "Shiroha Quiz",
            title = "首页",
            subtitle = ""
        )

        if (BuildConfig.LATEX_COMPARISON_ENABLED) {
            LatexComparisonCard(onGoPractice)
        }

        TodayMetrics(
            scopeTitle = practiceScopeTitle,
            scopeName = practiceScopeName,
            scopeSummary = practiceScopeSummary,
            todayPracticeCount = todayPracticeCount,
            pendingReviewTitle = pendingReviewTitle,
            pendingReviewCount = pendingReviewCount
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onGoPractice,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "继续练习",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onGoExam,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (QuizRepository.isGroupPracticeScope()) "当前题库考试" else "模拟考试",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        SettingsGroup(title = "快捷入口") {
            SettingsItem(
                icon = Icons.Rounded.Warning,
                title = "错题本",
                onClick = onOpenWrongBook,
                showChevron = true,
                trailing = { CountLabel(wrongCount) }
            )
            SettingsItemDivider()
            SettingsItem(
                icon = Icons.Rounded.Star,
                title = "收藏夹",
                onClick = onOpenFavorites,
                showChevron = true,
                trailing = { CountLabel(favoriteCount) }
            )
            SettingsItemDivider()
            SettingsItem(
                icon = Icons.Rounded.AutoStories,
                title = "题库管理",
                onClick = onOpenBankList,
                showChevron = true,
                trailing = { CountLabel(bankCount) }
            )
            SettingsItemDivider()
            SettingsItem(
                icon = Icons.Rounded.Timer,
                title = "学习记录",
                onClick = onOpenRecords,
                showChevron = true,
                trailing = { CountLabel(recordCount) }
            )
        }
    }
}

/** 今日学习状态：标签 + 大号数字，靠留白分隔，不使用任何卡片或边框。 */
@Composable
private fun TodayMetrics(
    scopeTitle: String,
    scopeName: String,
    scopeSummary: String,
    todayPracticeCount: Int,
    pendingReviewTitle: String,
    pendingReviewCount: Int
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "今日学习状态",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp)
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp)
        ) {
            MetricBlock(
                label = "今日练题",
                value = todayPracticeCount,
                modifier = Modifier.weight(1f)
            )
            MetricBlock(
                label = pendingReviewTitle,
                value = pendingReviewCount,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "$scopeTitle · $scopeName",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp)
        )
        if (scopeSummary.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = scopeSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun MetricBlock(
    label: String,
    value: Int,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "题",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 5.dp)
            )
        }
    }
}

@Composable
private fun CountLabel(value: Int) {
    Text(
        text = value.toString(),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

private fun isToday(timestamp: Long): Boolean {
    if (timestamp <= 0L) return false
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    return now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
}