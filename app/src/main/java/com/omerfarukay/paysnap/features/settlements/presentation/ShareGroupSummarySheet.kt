package com.omerfarukay.paysnap.features.settlements.presentation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.errors.localizedErrorMessage
import com.omerfarukay.paysnap.core.theme.AppColors
import com.omerfarukay.paysnap.core.theme.AppHaptics
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.ui.AppLoader
import com.omerfarukay.paysnap.core.ui.DenkCard
import com.omerfarukay.paysnap.core.utils.ToastManager
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseModel
import com.omerfarukay.paysnap.features.expenses.domain.GroupFinancialSummary
import com.omerfarukay.paysnap.features.groups.domain.GroupMember
import com.omerfarukay.paysnap.features.groups.domain.GroupModel
import com.omerfarukay.paysnap.features.settlements.data.GroupSummaryPdfGenerator
import com.omerfarukay.paysnap.features.settlements.domain.GroupSummaryReportBuilder
import com.omerfarukay.paysnap.features.settlements.domain.ReportLabels
import kotlinx.coroutines.launch

/**
 * Bottom sheet allowing users to export and share a group's balances & settlement plan
 * as a formatted A4 PDF report, plain text via Android Share Sheet, or clipboard copy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareGroupSummarySheet(
    group: GroupModel,
    members: List<GroupMember>,
    expenses: List<ExpenseModel>,
    summary: GroupFinancialSummary,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    var isGeneratingPdf by remember { mutableStateOf(false) }

    val deletedUserLabel = stringResource(R.string.deleted_user_label)

    val reportData = remember(group.name, members, expenses, summary, deletedUserLabel) {
        GroupSummaryReportBuilder.buildData(
            groupName = group.name,
            members = members,
            expenses = expenses,
            summary = summary,
            deletedUserLabel = deletedUserLabel,
        )
    }

    val labels = ReportLabels(
        reportTitle = stringResource(R.string.share_summary_report_title),
        generatedOn = stringResource(R.string.share_summary_generated_on),
        totalSpending = stringResource(R.string.total_spending),
        expensesLabel = stringResource(R.string.expenses_tab),
        membersLabel = stringResource(R.string.members_label),
        settlementsHeader = stringResource(R.string.share_summary_settlements_header),
        allSettledMessage = stringResource(R.string.share_summary_all_settled),
        balancesHeader = stringResource(R.string.share_summary_balances_header),
        paidLabel = stringResource(R.string.share_summary_paid_col),
        shareLabel = stringResource(R.string.share_summary_share_col),
        netLabel = stringResource(R.string.share_summary_net_col),
        recentExpensesHeader = stringResource(R.string.share_summary_recent_expenses),
        footerBrand = stringResource(R.string.share_summary_footer_brand),
        deletedUserLabel = deletedUserLabel,
        recentExpensesLimitNote = if (reportData.hasMoreExpenses) {
            stringResource(
                R.string.share_summary_recent_expenses_limit_note,
                GroupSummaryReportBuilder.MAX_RECENT_EXPENSES,
                reportData.expenseCount,
            )
        } else {
            ""
        },
    )

    val chooserTitle = stringResource(R.string.share_summary_title)
    val copiedToast = stringResource(R.string.share_summary_copied_toast)

    ModalBottomSheet(
        onDismissRequest = { if (!isGeneratingPdf) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.bg,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (!isGeneratingPdf) onDismiss() }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.close_button_tooltip),
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.share_summary_title),
                    style = AppTypography.H3.copy(color = colors.textPrimary),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Quick preview card
                DenkCard(
                    padding = PaddingValues(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.name,
                                style = AppTypography.BodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                ),
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val expensesCountText = pluralStringResource(
                                R.plurals.expenses_count,
                                reportData.expenseCount,
                                reportData.expenseCount,
                            )
                            val transfersCountText = pluralStringResource(
                                R.plurals.transfers_count,
                                reportData.settlements.size,
                                reportData.settlements.size,
                            )
                            Text(
                                text = "$expensesCountText  •  $transfersCountText",
                                style = AppTypography.Caption.copy(color = colors.textSecondary),
                            )
                        }
                        Text(
                            text = summary.currency.formatMinor(reportData.totalSpendingMinor),
                            style = AppTypography.monetary(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.primary,
                            ),
                        )
                    }
                }

                // 1. Share as PDF
                ShareOptionCard(
                    icon = Icons.Rounded.PictureAsPdf,
                    iconTint = AppColors.Negative,
                    title = stringResource(R.string.share_as_pdf_title),
                    subtitle = stringResource(R.string.share_as_pdf_subtitle),
                    isLoading = isGeneratingPdf,
                    onClick = {
                        if (isGeneratingPdf) return@ShareOptionCard
                        scope.launch {
                            isGeneratingPdf = true
                            try {
                                val pdfUri = GroupSummaryPdfGenerator.generatePdfUri(
                                    context = context,
                                    data = reportData,
                                    labels = labels,
                                )
                                AppHaptics.medium(view)
                                onDismiss()
                                GroupSummaryPdfGenerator.sharePdf(
                                    context = context,
                                    pdfUri = pdfUri,
                                    chooserTitle = chooserTitle,
                                    subject = "${group.name} — ${labels.reportTitle}",
                                )
                            } catch (e: Throwable) {
                                ToastManager.showError(context.localizedErrorMessage(e))
                            } finally {
                                isGeneratingPdf = false
                            }
                        }
                    },
                )

                // 2. Share as Text
                ShareOptionCard(
                    icon = Icons.Rounded.Description,
                    iconTint = colorScheme.primary,
                    title = stringResource(R.string.share_as_text_title),
                    subtitle = stringResource(R.string.share_as_text_subtitle),
                    isLoading = false,
                    onClick = {
                        val plainText = GroupSummaryReportBuilder.buildPlainText(reportData, labels)
                        AppHaptics.light(view)
                        onDismiss()
                        GroupSummaryPdfGenerator.shareText(
                            context = context,
                            text = plainText,
                            chooserTitle = chooserTitle,
                            subject = "${group.name} — ${labels.reportTitle}",
                        )
                    },
                )

                // 3. Copy to Clipboard
                ShareOptionCard(
                    icon = Icons.Rounded.ContentCopy,
                    iconTint = colors.textSecondary,
                    title = stringResource(R.string.share_copy_text_title),
                    subtitle = stringResource(R.string.share_copy_text_subtitle),
                    isLoading = false,
                    onClick = {
                        val plainText = GroupSummaryReportBuilder.buildPlainText(reportData, labels)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText(group.name, plainText))
                        AppHaptics.light(view)
                        ToastManager.showSuccess(copiedToast)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun ShareOptionCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    isLoading: Boolean,
    onClick: () -> Unit,
) {
    val colors = DenkThemeTokens.colors
    DenkCard(
        onClick = onClick,
        padding = PaddingValues(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconTint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    AppLoader(size = 22.dp, color = iconTint)
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = AppTypography.BodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                    ),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = AppTypography.Caption.copy(color = colors.textSecondary),
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
