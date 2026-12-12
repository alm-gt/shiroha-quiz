package com.yiqiu.shirohaquiz.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.R
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.state.FavoriteQuestionEntry
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.ui.components.ActionPillButton
import com.yiqiu.shirohaquiz.ui.components.EmptyStateIllustration
import com.yiqiu.shirohaquiz.ui.components.MathText
import com.yiqiu.shirohaquiz.state.BankFilterPreferences
import com.yiqiu.shirohaquiz.state.BankFiltering
import com.yiqiu.shirohaquiz.ui.components.BankFilterBar
import com.yiqiu.shirohaquiz.ui.components.BankFilterOption
import com.yiqiu.shirohaquiz.ui.components.BankFilterSheet
import com.yiqiu.shirohaquiz.ui.components.ShirohaHeader
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 收藏夹：顶部只保留「全部 / 当前题库」分段，列表改成单行紧凑样式，
 * 练习入口固定在底栏，永远不被列表推走。
 */
@Composable
fun FavoriteScreen(
    onBack: () -> Unit,
    onGoPractice: () -> Unit
) {
    val context = LocalContext.current
    val favorites = QuizRepository.favoriteQuestions.toList()
    // 题库筛选偏好：null = 全部题库；持久化在独立的 SharedPreferences 里，下次进入保持。
    var selectedBankIdForFilter by rememberSaveable {
        mutableStateOf(
            BankFiltering.sanitize(
                BankFilterPreferences.favoriteBankId(context),
                QuizRepository.banks.map { it.id }
            )
        )
    }
    var showBankFilterSheet by rememberSaveable { mutableStateOf(false) }

    val selectedFilterBank = selectedBankIdForFilter?.let { id -> QuizRepository.banks.firstOrNull { it.id == id } }
    val visibleFavorites = BankFiltering.byBank(favorites, selectedFilterBank?.id) { it.bankId }
    // 抽屉里的每行题数：该题库在当前收藏夹口径下的条数
    val favoriteCountByBank = remember(favorites) {
        BankFiltering.countsByBank(favorites) { it.bankId }
    }
    val bankFilterOptions = remember(favorites) {
        QuizRepository.banks.map { bank ->
            BankFilterOption(
                bankId = bank.id,
                name = bank.name,
                count = favoriteCountByBank[bank.id] ?: 0,
                groupName = bank.groupName
            )
        }
    }

    if (showBankFilterSheet) {
        BankFilterSheet(
            title = "按题库筛选收藏",
            options = bankFilterOptions,
            totalCount = favorites.size,
            selectedBankId = selectedFilterBank?.id,
            onSelect = { bankId ->
                selectedBankIdForFilter = bankId
                BankFilterPreferences.setFavoriteBankId(context, bankId)
                showBankFilterSheet = false
            },
            onDismiss = { showBankFilterSheet = false }
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (favorites.isNotEmpty()) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ShirohaSpacing.Xl, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = {
                                if (QuizRepository.startFavoritePractice(visibleFavorites)) {
                                    onGoPractice()
                                }
                            },
                            enabled = visibleFavorites.isNotEmpty(),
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
                                text = if (visibleFavorites.isEmpty()) {
                                    "暂无可练习的收藏"
                                } else {
                                    "练习收藏 ${visibleFavorites.size} 题"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = ShirohaSpacing.Xl),
            contentPadding = PaddingValues(top = ShirohaSpacing.Sm, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(ShirohaSpacing.Md)
        ) {
            item {
                ShirohaHeader(
                    kicker = "Favorites",
                    title = "收藏夹",
                    subtitle = ""
                )
            }

            if (favorites.isEmpty()) {
                item {
                    EmptyStateIllustration(
                        title = "收藏夹为空",
                        message = "练习时点星标，即可收藏重点题。",
                        imageRes = R.drawable.illus_favorite_hint_webp,
                        action = {
                            Spacer(Modifier.height(12.dp))
                            ActionPillButton(
                                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                text = "返回首页",
                                primary = false,
                                modifier = Modifier.height(44.dp),
                                onClick = onBack
                            )
                        }
                    )
                }
            } else {
                item {
                    // 筛选栏即统计行：点一下换题库，不再占用一整行分段控件
                    BankFilterBar(
                        selectedName = selectedFilterBank?.name ?: "全部题库",
                        count = visibleFavorites.size,
                        onClick = { showBankFilterSheet = true }
                    )
                }
                if (visibleFavorites.isEmpty()) {
                    item {
                        Text(
                            text = if (selectedFilterBank != null) {
                                "「${selectedFilterBank.name}」还没有收藏题，切换到全部题库看看。"
                            } else {
                                "当前题库还没有收藏题，切回「全部」看看。"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(
                        items = visibleFavorites,
                        key = { entry -> "${entry.bankId}#${entry.question.id}" }
                    ) { entry ->
                        FavoriteCompactRow(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteCompactRow(entry: FavoriteQuestionEntry) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 题型 Tag：单行小胶囊，不占额外高度
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = typeLabel(entry.question.type),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                MathText(
                    text = favoriteQuestionDisplayTitle(entry),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${entry.bankName} · 收藏 ${formatTimestamp(entry.favoritedAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = { QuizRepository.removeFavoriteQuestion(entry) }) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "取消收藏",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    }
}

private fun favoriteQuestionDisplayTitle(entry: FavoriteQuestionEntry): String {
    val number = entry.question.number.trim()
    val stem = entry.question.question.trim()
    val safeNumber = number.takeUnless(::isSuspiciousFavoriteQuestionNumber)

    return when {
        safeNumber.isNullOrBlank() -> stem
        stem.isBlank() -> safeNumber
        else -> "$safeNumber. $stem"
    }
}

private fun isSuspiciousFavoriteQuestionNumber(number: String): Boolean {
    if (number.isBlank()) return false
    val compact = number.replace(Regex("""\s+"""), "")
    if (compact.length > 24) return true

    val numericParts = Regex("""\d+""").findAll(compact).count()
    val dashCount = compact.count { it == '-' || it == '－' || it == '—' || it == '–' }
    return numericParts >= 4 && dashCount >= 3
}

private fun typeLabel(type: QuestionType): String = when (type) {
    QuestionType.SINGLE -> "单选题"
    QuestionType.MULTIPLE -> "多选题"
    QuestionType.JUDGE -> "判断题"
    QuestionType.CLOZE -> "完形填空"
    QuestionType.BLANK -> "填空题"
    QuestionType.SHORT -> "简答题"
}

private fun formatTimestamp(timestamp: Long): String {
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
}