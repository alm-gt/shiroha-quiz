package com.yiqiu.shirohaquiz.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yiqiu.shirohaquiz.ui.theme.ShirohaSpacing

/** 筛选抽屉里的一行：题库 id、名称、当前口径下的题数、所在分组（可选）。 */
internal data class BankFilterOption(
    val bankId: String,
    val name: String,
    val count: Int,
    val groupName: String = ""
)

/**
 * 可点击的筛选栏：`[全部题库] 共 12 题 ▼`。
 *
 * 取代原来的 `SegmentedSwitch(全部/当前题库)`——两档分段只能表达「当前题库」，
 * 题库一多就没法精准定位；这里把选择权交给抽屉，任意题库都能选。
 */
@Composable
internal fun BankFilterBar(
    selectedName: String,
    count: Int,
    modifier: Modifier = Modifier,
    unit: String = "题",
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .shirohaNoRippleClickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "[$selectedName]",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "共 $count $unit",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        if (enabled) {
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = "切换题库",
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * 题库筛选抽屉：顶部「全部题库（总数）」，下面按分组列出各题库及题数，单选即时生效。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BankFilterSheet(
    title: String,
    options: List<BankFilterOption>,
    totalCount: Int,
    selectedBankId: String?,
    allLabel: String = "全部题库",
    unit: String = "题",
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val grouped = options
        .groupBy { it.groupName.ifBlank { DEFAULT_FILTER_GROUP } }
        .entries
        .sortedBy { entry -> if (entry.key == DEFAULT_FILTER_GROUP) "" else entry.key }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ShirohaSpacing.Xl)
                .padding(bottom = 28.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            BankFilterRow(
                name = allLabel,
                detail = "共 $totalCount $unit",
                selected = selectedBankId == null,
                onSelect = { onSelect(null) }
            )
            grouped.forEach { entry ->
                if (entry.key.isNotBlank()) {
                    Text(
                        text = entry.key,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                    )
                }
                entry.value.forEach { option ->
                    BankFilterRow(
                        name = option.name,
                        detail = "${option.count} $unit",
                        selected = selectedBankId == option.bankId,
                        onSelect = { onSelect(option.bankId) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BankFilterRow(
    name: String,
    detail: String,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(10.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.height(0.dp))
    }
}

private const val DEFAULT_FILTER_GROUP = "未分组"
