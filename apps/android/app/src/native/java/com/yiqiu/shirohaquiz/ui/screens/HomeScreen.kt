package com.yiqiu.shirohaquiz.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import com.yiqiu.shirohaquiz.ui.components.shirohaNoRippleClickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.BuildConfig
import com.yiqiu.shirohaquiz.R
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.components.GlassCard
import com.yiqiu.shirohaquiz.ui.components.IllustrationHeroCard
import com.yiqiu.shirohaquiz.ui.components.ShirohaHeader
import com.yiqiu.shirohaquiz.ui.theme.ShirohaColors
import com.yiqiu.shirohaquiz.ui.theme.ShirohaDimens
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing
import java.util.Calendar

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
    val activeBank = QuizRepository.activeBank()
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
    val homeSectionGap = ShirohaSpacing.Lg

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val shortcutGridMinHeight = 224.dp * density.fontScale.coerceIn(1f, 1.2f)
        var compactHomeLayout by remember(maxHeight, shortcutGridMinHeight) { mutableStateOf(false) }
        val homeScrollState = rememberScrollState()
        val homeContentModifier = if (compactHomeLayout) {
            Modifier
                .fillMaxSize()
                .verticalScroll(homeScrollState)
        } else {
            Modifier.fillMaxSize()
        }
        Column(
            modifier = homeContentModifier
                .padding(horizontal = ShirohaSpacing.Xl, vertical = ShirohaSpacing.Sm)
        ) {
            ShirohaHeader(
                kicker = "Shiroha Quiz",
                title = "首页",
                subtitle = ""
            )

            Spacer(Modifier.height(homeSectionGap))

            if (BuildConfig.LATEX_COMPARISON_ENABLED) {
                LatexComparisonCard(onGoPractice)
                Spacer(Modifier.height(homeSectionGap))
            }

            TodayStatusCard(
                scopeTitle = practiceScopeTitle,
                scopeName = practiceScopeName,
                scopeSummary = practiceScopeSummary,
                todayPracticeCount = todayPracticeCount,
                pendingReviewTitle = pendingReviewTitle,
                pendingReviewCount = pendingReviewCount,
                examButtonText = if (QuizRepository.isGroupPracticeScope()) "当前题库考试" else "模拟考试",
                onGoPractice = onGoPractice,
                onGoExam = onGoExam
            )

            Spacer(Modifier.height(homeSectionGap))

            HomeShortcutGrid(
                bankCount = bankCount,
                favoriteCount = QuizRepository.favoriteQuestions.size,
                wrongCount = QuizRepository.wrongBookEntriesForCurrentScope().size,
                recordCount = QuizRepository.studyRecords.size,
                onOpenBankList = onOpenBankList,
                onOpenWrongBook = onOpenWrongBook,
                onOpenFavorites = onOpenFavorites,
                onOpenRecords = onOpenRecords,
                modifier = if (compactHomeLayout) {
                    Modifier
                        .fillMaxWidth()
                        .height(shortcutGridMinHeight)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = homeSectionGap)
                        .onSizeChanged { size ->
                            val gridHeight = with(density) { size.height.toDp() }
                            if (gridHeight < shortcutGridMinHeight) {
                                compactHomeLayout = true
                            }
                        }
                }
            )

            if (compactHomeLayout) {
                Spacer(Modifier.height(homeSectionGap))
            }
        }
    }
}

@Composable
private fun TodayStatusCard(
    scopeTitle: String,
    scopeName: String,
    scopeSummary: String,
    todayPracticeCount: Int,
    pendingReviewTitle: String,
    pendingReviewCount: Int,
    examButtonText: String,
    onGoPractice: () -> Unit,
    onGoExam: () -> Unit
) {
    val currentBankHeight = 60.dp
    val metricCardHeight = 56.dp
    val actionButtonHeight = 46.dp

    GlassCard(contentPadding = ShirohaSpacing.Lg) {
        Text(
            text = "今日学习状态",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        MiniStatusCard(
            title = scopeTitle,
            value = "$scopeName · $scopeSummary",
            modifier = Modifier
                .fillMaxWidth()
                .height(currentBankHeight)
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStatusCard(
                title = "今日练题",
                value = "${todayPracticeCount} 题",
                modifier = Modifier
                    .weight(1f)
                    .height(metricCardHeight)
            )
            MiniStatusCard(
                title = pendingReviewTitle,
                value = "${pendingReviewCount} 题",
                modifier = Modifier
                    .weight(1f)
                    .height(metricCardHeight)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onGoPractice,
                modifier = Modifier
                    .weight(1f)
                    .height(actionButtonHeight),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "继续练习",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = onGoExam,
                modifier = Modifier
                    .weight(1f)
                    .height(actionButtonHeight),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = examButtonText,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MiniStatusCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = ShirohaColors.CardWhite62,
        border = BorderStroke(ShirohaDimens.Hairline, ShirohaColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HomeShortcutGrid(
    bankCount: Int,
    favoriteCount: Int,
    wrongCount: Int,
    recordCount: Int,
    onOpenBankList: () -> Unit,
    onOpenWrongBook: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenRecords: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shortcuts = listOf(
        HomeShortcut(Icons.Rounded.Warning, "错题本", wrongCount.toString(), "复习错题", onOpenWrongBook),
        HomeShortcut(Icons.Rounded.Star, "收藏夹", favoriteCount.toString(), "查看收藏", onOpenFavorites),
        HomeShortcut(Icons.Rounded.AutoStories, "题库管理", bankCount.toString(), "管理题库", onOpenBankList),
        HomeShortcut(Icons.Rounded.Timer, "学习记录", recordCount.toString(), "查看记录", onOpenRecords)
    )
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier,
        contentPadding = PaddingValues(0.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false
    ) {
        items(shortcuts) { shortcut ->
            HomeShortcutCard(
                icon = shortcut.icon,
                label = shortcut.label,
                value = shortcut.value,
                desc = shortcut.desc,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HomeShortcutCardMinHeight),
                onClick = shortcut.onClick
            )
        }
    }
}

private data class HomeShortcut(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val desc: String,
    val onClick: () -> Unit
)

private val HomeShortcutCardMinHeight = 92.dp

@Composable
private fun HomeShortcutCard(
    icon: ImageVector,
    label: String,
    value: String,
    desc: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .shirohaNoRippleClickable(onClick = onClick),
        shape = RoundedCornerShape(26.dp),
        color = ShirohaColors.CardWhite72,
        border = BorderStroke(ShirohaDimens.Hairline, ShirohaColors.LineSoft)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun isToday(timestamp: Long): Boolean {
    if (timestamp <= 0L) return false
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    return now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
}
