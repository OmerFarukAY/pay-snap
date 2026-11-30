package com.omerfarukay.paysnap.features.expenses.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.DenkBalancePill
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupFinancialSummary
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import kotlin.math.roundToInt

/**
 * Exact 1:1 port of lib/features/expenses/presentation/group_insights_sheet.dart.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupInsightsSheet(
    group: GroupModel,
    members: List<GroupMember>,
    expenses: List<ExpenseModel>,
    summary: GroupFinancialSummary,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val currency = summary.currency
    val totalSpending = summary.totalGroupSpendingMinor
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.9f).dp

    val sortedCategories = remember(expenses, summary.currencyCode) {
        val map = LinkedHashMap<ExpenseCategory, Long>()
        expenses.forEach { exp ->
            if (exp.currency.equals(summary.currencyCode, ignoreCase = true)) {
                map[exp.category] = (map[exp.category] ?: 0L) + exp.totalMinor
            }
        }
        map.entries.sortedByDescending { it.value }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.bg,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_button_tooltip),
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.spending_insights),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                // Total Spending Card
                DenkCard(
                    padding = PaddingValues(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.total_spending),
                            style = AppTypography.LabelSmall.copy(
                                color = colors.textPrimary.copy(alpha = 0.6f),
                            ),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = currency.formatMinor(totalSpending),
                            style = AppTypography.monetary(
                                fontSize = 32.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                            ),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                R.string.insights_expense_count,
                                expenses.size,
                                group.name,
                            ),
                            style = AppTypography.BodySmall.copy(
                                color = colors.textPrimary.copy(alpha = 0.5f),
                            ),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 1. SPENDING BY CATEGORY
                Text(
                    text = stringResource(R.string.spending_by_category),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (sortedCategories.isEmpty()) {
                    DenkCard(
                        padding = PaddingValues(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.no_category_data),
                                style = AppTypography.BodySmall.copy(color = colors.textSecondary),
                            )
                        }
                    }
                } else {
                    DenkCard(
                        padding = PaddingValues(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            sortedCategories.forEach { (cat, amount) ->
                                val fraction = if (totalSpending > 0L) {
                                    (amount.toFloat() / totalSpending.toFloat()).coerceIn(0f, 1f)
                                } else 0f
                                val pct = (fraction * 100f).roundToInt()

                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(cat.color.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = cat.icon,
                                                contentDescription = null,
                                                tint = cat.color,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = stringResource(cat.labelRes),
                                            modifier = Modifier.weight(1f),
                                            style = AppTypography.BodyMedium.copy(
                                                fontWeight = FontWeight.Medium,
                                                color = colors.textPrimary,
                                            ),
                                        )
                                        Text(
                                            text = "$pct%",
                                            style = AppTypography.Caption.copy(
                                                color = colors.textPrimary.copy(alpha = 0.5f),
                                            ),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = currency.formatMinor(amount),
                                            style = AppTypography.monetary(
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textPrimary,
                                            ),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = { fraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = cat.color,
                                        trackColor = colorScheme.surfaceContainerHighest,
                                        drawStopIndicator = {},
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 2. MEMBER CONTRIBUTIONS OVERVIEW
                Text(
                    text = stringResource(R.string.member_contributions),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(12.dp))

                DenkCard(
                    padding = PaddingValues(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        members.forEach { m ->
                            val bal = summary.memberBalances[m.uid]
                            val paid = bal?.totalPaidMinor ?: 0L
                            val share = bal?.totalOwedMinor ?: 0L
                            val paidFraction = if (totalSpending > 0L) {
                                (paid.toFloat() / totalSpending.toFloat()).coerceIn(0f, 1f)
                            } else 0f

                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (m.displayName == "Deleted User") {
                                            stringResource(R.string.deleted_user_label)
                                        } else m.displayName,
                                        style = AppTypography.BodyMedium.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                        ),
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.insights_paid_label,
                                            currency.formatMinor(paid),
                                        ),
                                        style = AppTypography.monetary(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.primary,
                                        ),
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.insights_fair_share_label,
                                            currency.formatMinor(share),
                                        ),
                                        style = AppTypography.BodySmall.copy(
                                            color = colors.textPrimary.copy(alpha = 0.5f),
                                        ),
                                    )
                                    DenkBalancePill(
                                        balanceMinor = bal?.netBalanceMinor ?: 0L,
                                        currency = currency,
                                        fontSize = 11.sp,
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { paidFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = colorScheme.primary,
                                    trackColor = colorScheme.surfaceContainerHighest,
                                    drawStopIndicator = {},
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}
