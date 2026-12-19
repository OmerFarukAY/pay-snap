package com.omerfarukay.paysnap.features.expenses.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.omerfarukay.paysnap.features.expenses.domain.GroupAnalyticsCalculator
import com.omerfarukay.paysnap.features.expenses.domain.GroupFinancialSummary
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel

/**
 * Group spending insights bottom sheet with interactive Compose Canvas charts
 * (Donut category breakdown + Daily spending trend) and member contributions.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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

    val analytics = remember(expenses, summary.currencyCode) {
        GroupAnalyticsCalculator.calculate(
            expenses = expenses,
            currencyCode = summary.currencyCode,
        )
    }
    var selectedCategory by remember(summary.currencyCode) {
        mutableStateOf<ExpenseCategory?>(null)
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
                        Spacer(modifier = Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.insights_expense_count,
                                    analytics.expenseCount,
                                    group.name,
                                ),
                                style = AppTypography.BodySmall.copy(
                                    color = colors.textSecondary,
                                ),
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                            if (analytics.expenseCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colorScheme.primary.copy(alpha = 0.1f))
                                        .padding(horizontal = 10.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.insights_avg_per_expense,
                                            currency.formatMinor(analytics.averagePerExpenseMinor),
                                        ),
                                        style = AppTypography.Caption.copy(
                                            color = colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 1. SPENDING BY CATEGORY (Interactive Donut Chart + Rows)
                Text(
                    text = stringResource(R.string.spending_by_category),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (analytics.categorySlices.isEmpty()) {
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
                        Column {
                            CategoryDonutChart(
                                slices = analytics.categorySlices,
                                totalMinor = analytics.totalMinor,
                                currency = currency,
                                selectedCategory = selectedCategory,
                                onSelectCategory = { selectedCategory = it },
                            )

                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider(color = colors.border)
                            Spacer(modifier = Modifier.height(12.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                analytics.categorySlices.forEach { slice ->
                                    val cat = slice.category
                                    val isSelected = selectedCategory == cat

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isSelected) cat.color.copy(alpha = if (colors.isDark) 0.14f else 0.08f)
                                                else Color.Transparent
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (isSelected) cat.color.copy(alpha = 0.35f) else Color.Transparent,
                                                shape = RoundedCornerShape(12.dp),
                                            )
                                            .clickable {
                                                selectedCategory = if (isSelected) null else cat
                                            }
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                    ) {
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
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = colors.textPrimary,
                                                ),
                                            )
                                            Text(
                                                text = "${slice.percentage}%",
                                                style = AppTypography.Caption.copy(
                                                    color = if (isSelected) cat.color else colors.textPrimary.copy(alpha = 0.5f),
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                ),
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = currency.formatMinor(slice.totalMinor),
                                                style = AppTypography.monetary(
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.textPrimary,
                                                ),
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            progress = { slice.fraction },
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
                }

                // 2. SPENDING TREND (Vertical Canvas Bar Chart)
                if (analytics.dailySeries.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = stringResource(R.string.insights_spending_trend),
                        style = AppTypography.H3.copy(color = colors.textPrimary),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    DenkCard(
                        padding = PaddingValues(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SpendingTrendBarChart(
                            points = analytics.dailySeries,
                            currency = currency,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // 3. MEMBER CONTRIBUTIONS OVERVIEW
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
