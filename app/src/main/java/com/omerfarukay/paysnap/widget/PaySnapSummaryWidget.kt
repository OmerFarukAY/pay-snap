package com.omerfarukay.paysnap.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.omerfarukay.paysnap.MainActivity
import com.omerfarukay.paysnap.R

object WidgetActions {
    const val EXTRA_ACTION = "widget_action"
    const val EXTRA_GROUP_ID = "widget_group_id"
    const val ACTION_ADD_EXPENSE = "add_expense"
    const val ACTION_SCAN_RECEIPT = "scan_receipt"

    val KEY_ACTION = ActionParameters.Key<String>(EXTRA_ACTION)
    val KEY_GROUP_ID = ActionParameters.Key<String>(EXTRA_GROUP_ID)
}

/**
 * Compact, high-utility Jetpack Glance home-screen widget displaying the user's
 * live net balance for their active group plus one-tap "Add Expense" and "Scan Receipt" shortcuts.
 */
class PaySnapSummaryWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = runCatching { WidgetSummaryStore.read(context) }.getOrDefault(WidgetSummaryData())
        val summaryFlow = WidgetSummaryStore.observe(context)

        provideContent {
            val summary by summaryFlow.collectAsState(initial = initial)
            GlanceTheme {
                PaySnapWidgetContent(context = context, summary = summary)
            }
        }
    }
}

class PaySnapWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PaySnapSummaryWidget()
}

@Composable
private fun PaySnapWidgetContent(
    context: Context,
    summary: WidgetSummaryData,
) {
    val cardBg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF18181B))
    val secondaryBtnBg = ColorProvider(day = Color(0xFFF1F5F9), night = Color(0xFF27272A))
    val primaryBg = ColorProvider(day = Color(0xFF0F766E), night = Color(0xFF14B8A6))
    val onPrimaryText = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF042F2E))
    val pillBg = ColorProvider(day = Color(0xFFF0FDFA), night = Color(0xFF134E4A))
    val pillText = ColorProvider(day = Color(0xFF0F766E), night = Color(0xFF5EEAD4))
    val textPrimary = ColorProvider(day = Color(0xFF0F172A), night = Color(0xFFFAFAFA))
    val textSecondary = ColorProvider(day = Color(0xFF475569), night = Color(0xFFA1A1AA))

    val positiveFg = ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF4ADE80))
    val positiveBg = ColorProvider(day = Color(0xFFDCFCE7), night = Color(0xFF052E16))
    val negativeFg = ColorProvider(day = Color(0xFFDC2626), night = Color(0xFFF87171))
    val negativeBg = ColorProvider(day = Color(0xFFFEE2E2), night = Color(0xFF450A0A))

    val openAppAction = actionStartActivity<MainActivity>()
    val addExpenseAction = actionStartActivity<MainActivity>(
        actionParametersOf(
            WidgetActions.KEY_ACTION to WidgetActions.ACTION_ADD_EXPENSE,
            WidgetActions.KEY_GROUP_ID to summary.activeGroupId,
        )
    )
    val scanReceiptAction = actionStartActivity<MainActivity>(
        actionParametersOf(
            WidgetActions.KEY_ACTION to WidgetActions.ACTION_SCAN_RECEIPT,
            WidgetActions.KEY_GROUP_ID to summary.activeGroupId,
        )
    )

    val (balanceColor, statusBg, statusText) = when {
        summary.userNetMinor > 0L -> Triple(
            positiveFg,
            positiveBg,
            context.getString(R.string.widget_status_owed),
        )
        summary.userNetMinor < 0L -> Triple(
            negativeFg,
            negativeBg,
            context.getString(R.string.widget_status_owe),
        )
        else -> Triple(
            textPrimary,
            secondaryBtnBg,
            context.getString(R.string.widget_status_settled),
        )
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(cardBg)
            .clickable(openAppAction)
            .padding(14.dp),
    ) {
        // Header: Denk Logo + Active Group Name + Group Count Pill
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(24.dp)
                    .cornerRadius(7.dp)
                    .background(pillBg),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_denk_logo),
                    contentDescription = context.getString(R.string.app_name),
                    colorFilter = ColorFilter.tint(pillText),
                    modifier = GlanceModifier.size(15.dp),
                )
            }
            Spacer(modifier = GlanceModifier.width(8.dp))
            Text(
                text = summary.activeGroupName.ifBlank { context.getString(R.string.app_name) },
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(
                    color = textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .cornerRadius(999.dp)
                    .background(pillBg)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = context.resources.getQuantityString(
                        R.plurals.groups_count,
                        summary.groupCount,
                        summary.groupCount,
                    ),
                    style = TextStyle(
                        color = pillText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        // Middle: Live Net Balance & Group Total
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (summary.groupCount == 0) {
                Text(
                    text = context.getString(R.string.widget_empty_state),
                    style = TextStyle(
                        color = textSecondary,
                        fontSize = 12.sp,
                    ),
                    maxLines = 2,
                )
            } else if (!summary.hasFinancialSnapshot) {
                Text(
                    text = context.getString(R.string.widget_tap_to_sync_balance),
                    style = TextStyle(
                        color = textSecondary,
                        fontSize = 12.sp,
                    ),
                    maxLines = 2,
                )
            } else {
                val netFormatted = summary.formattedNet()
                val netFontSize = when {
                    netFormatted.length > 11 -> 16.sp
                    netFormatted.length > 8 -> 18.sp
                    else -> 22.sp
                }
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = netFormatted,
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(
                            color = balanceColor,
                            fontSize = netFontSize,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    Box(
                        modifier = GlanceModifier
                            .cornerRadius(999.dp)
                            .background(statusBg)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = statusText,
                            style = TextStyle(
                                color = balanceColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = context.getString(
                        R.string.widget_spending_meta,
                        summary.formattedTotalSpending(),
                        summary.pendingTransfersCount,
                    ),
                    style = TextStyle(
                        color = textSecondary,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        // Bottom: Two Real Quick-Action Buttons
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(36.dp)
                    .cornerRadius(11.dp)
                    .background(secondaryBtnBg)
                    .clickable(if (summary.groupCount > 0) addExpenseAction else openAppAction),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = context.getString(R.string.widget_quick_add_expense),
                    style = TextStyle(
                        color = textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(modifier = GlanceModifier.width(8.dp))
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(36.dp)
                    .cornerRadius(11.dp)
                    .background(primaryBg)
                    .clickable(if (summary.groupCount > 0) scanReceiptAction else openAppAction),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = context.getString(R.string.widget_quick_scan_receipt),
                    style = TextStyle(
                        color = onPrimaryText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}
