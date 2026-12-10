package com.omerfarukay.paysnap.features.expenses.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs

@Composable
fun ExpenseItemTile(
    expense: ExpenseModel,
    members: List<GroupMember>,
    currentUserId: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DenkThemeTokens.colors
    val currency = remember(expense.currency) { Currency.fromCode(expense.currency) }
    val currentLocale = Locale.getDefault()
    val dateFormat = remember(currentLocale) { SimpleDateFormat("MMM d", currentLocale) }

    val paidByMe = expense.payers[currentUserId] ?: 0L
    val owedByMe = expense.splits[currentUserId] ?: 0L
    val myNetMinor = paidByMe - owedByMe
    val category = expense.category

    val youPaidLabel = stringResource(R.string.you_paid)
    val paidByLabel = stringResource(R.string.paid_by)
    val deletedUserLabel = stringResource(R.string.deleted_user_label)
    val leftSuffix = stringResource(R.string.member_left_suffix)

    val (payerSummary, isPayerLeft) = remember(expense.payers, members, currentUserId, youPaidLabel, paidByLabel, deletedUserLabel, leftSuffix) {
        if (expense.payers.size == 1) {
            val payerUid = expense.payers.keys.first()
            if (payerUid == currentUserId) {
                youPaidLabel to false
            } else {
                val member = members.firstOrNull { it.uid == payerUid }
                val left = member == null || member.hasLeft
                val rawName = member?.displayName ?: "Member"
                val name = if (rawName == "Deleted User") deletedUserLabel else rawName
                "$paidByLabel $name${if (left) leftSuffix else ""}" to left
            }
        } else {
            "$paidByLabel ${expense.payers.size}" to false
        }
    }

    val totalFormatted = currency.formatMinor(expense.totalMinor)
    val semanticLabel = when {
        myNetMinor > 0L -> stringResource(
            R.string.expense_tile_owed_semantics,
            expense.title,
            totalFormatted,
            payerSummary,
            currency.formatMinor(myNetMinor),
        )
        myNetMinor < 0L -> stringResource(
            R.string.expense_tile_owe_semantics,
            expense.title,
            totalFormatted,
            payerSummary,
            currency.formatMinor(abs(myNetMinor)),
        )
        else -> stringResource(
            R.string.expense_tile_settled_semantics,
            expense.title,
            totalFormatted,
            payerSummary,
        )
    }

    DenkCard(
        onClick = onClick,
        padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = semanticLabel
            },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(category.color.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = category.icon,
                    contentDescription = null,
                    tint = category.color,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = expense.title,
                    style = AppTypography.BodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = payerSummary,
                        style = AppTypography.BodySmall.copy(
                            color = colors.textPrimary.copy(alpha = if (isPayerLeft) 0.38f else 0.6f),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = " • ${dateFormat.format(expense.date)}",
                        style = AppTypography.BodySmall.copy(
                            color = colors.textPrimary.copy(alpha = 0.45f),
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = totalFormatted,
                    style = AppTypography.monetary(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                )
                Spacer(modifier = Modifier.height(4.dp))
                when {
                    myNetMinor > 0L -> Text(
                        text = "+${currency.formatMinor(myNetMinor)}",
                        style = AppTypography.monetary(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Positive,
                        ),
                    )
                    myNetMinor < 0L -> Text(
                        text = "-${currency.formatMinor(abs(myNetMinor))}",
                        style = AppTypography.monetary(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.Negative,
                        ),
                    )
                    paidByMe > 0L -> Text(
                        text = stringResource(R.string.settled_badge),
                        style = AppTypography.Caption.copy(
                            color = colors.textPrimary.copy(alpha = 0.5f),
                        ),
                    )
                }
            }
        }
    }
}
