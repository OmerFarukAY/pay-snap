package com.omerfarukay.paysnap.features.expenses.presentation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omerfarukay.paysnap.R
import com.omerfarukay.paysnap.core.theme.AppTypography
import com.omerfarukay.paysnap.core.theme.DenkThemeTokens
import com.omerfarukay.paysnap.core.constants.Currency
import com.omerfarukay.paysnap.features.expenses.domain.CategorySlice
import com.omerfarukay.paysnap.features.expenses.domain.DailySpendingPoint
import com.omerfarukay.paysnap.features.expenses.domain.ExpenseCategory
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Interactive animated Compose Canvas Donut Chart for category spending breakdown.
 * Supports tapping directly on a slice or toggling selection externally from category rows.
 */
@Composable
fun CategoryDonutChart(
    slices: List<CategorySlice>,
    totalMinor: Long,
    currency: Currency,
    selectedCategory: ExpenseCategory?,
    onSelectCategory: (ExpenseCategory?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    var animationTriggered by remember { mutableStateOf(false) }

    LaunchedEffect(slices) {
        animationTriggered = true
    }

    val sweepProgress by animateFloatAsState(
        targetValue = if (animationTriggered) 1f else 0f,
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "donutSweep",
    )

    val selectedSlice = remember(slices, selectedCategory) {
        slices.firstOrNull { it.category == selectedCategory }
    }

    // Precompute angle ranges for hit-testing taps directly on the ring
    val sliceAngles = remember(slices) {
        var cursor = 0f
        slices.map { slice ->
            val sweep = slice.fraction * 360f
            val start = cursor
            cursor += sweep
            Triple(slice.category, start, sweep)
        }
    }

    val ringSize = 204.dp
    val baseStrokeDp = 24.dp
    val selectedStrokeDp = 30.dp
    val trackColor = colorScheme.surfaceContainerHighest

    val animatedSelectedStroke by animateDpAsState(
        targetValue = if (selectedCategory != null) selectedStrokeDp else baseStrokeDp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "donutSelectedStroke",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("category_donut_chart"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .size(ringSize)
                    .pointerInput(sliceAngles, selectedCategory) {
                        detectTapGestures { offset ->
                            val centerX = size.width / 2f
                            val centerY = size.height / 2f
                            val dx = offset.x - centerX
                            val dy = offset.y - centerY
                            val distance = hypot(dx, dy)
                            val outerRadius = minOf(size.width, size.height) / 2f
                            val innerRadius = outerRadius - selectedStrokeDp.toPx() * 1.4f

                            if (distance in innerRadius..outerRadius) {
                                // Convert atan2 to degrees starting at 12 o'clock (-90 deg) clockwise
                                val rawAngle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                                val normalized = (rawAngle + 90f + 360f) % 360f
                                val hit = sliceAngles.firstOrNull { (_, start, sweep) ->
                                    normalized >= start && normalized < start + sweep
                                }?.first
                                if (hit != null) {
                                    onSelectCategory(if (hit == selectedCategory) null else hit)
                                }
                            } else {
                                onSelectCategory(null)
                            }
                        }
                    },
            ) {
                val maxStrokePx = selectedStrokeDp.toPx()
                val baseStrokePx = baseStrokeDp.toPx()
                val activeStrokePx = animatedSelectedStroke.toPx()
                val inset = maxStrokePx / 2f + 2.dp.toPx()
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)

                // Subtle background track
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = baseStrokePx, cap = StrokeCap.Butt),
                )

                val gapAngle = if (slices.size > 1) 2.2f else 0f
                var currentStart = -90f

                for (slice in slices) {
                    val fullSweep = slice.fraction * 360f * sweepProgress
                    val drawSweep = (fullSweep - gapAngle).coerceAtLeast(if (fullSweep > 0.5f) 1f else 0f)
                    val isSelected = selectedCategory == slice.category
                    val alpha = when {
                        selectedCategory == null -> 1f
                        isSelected -> 1f
                        else -> 0.25f
                    }
                    val strokePx = if (isSelected) activeStrokePx else baseStrokePx

                    drawArc(
                        color = slice.category.color.copy(alpha = alpha),
                        startAngle = currentStart + gapAngle / 2f,
                        sweepAngle = drawSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                    )
                    currentStart += fullSweep
                }
            }

            // Center interactive summary
            AnimatedContent(
                targetState = selectedSlice,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "donutCenterLabel",
            ) { active ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 36.dp),
                ) {
                    if (active != null) {
                        Icon(
                            imageVector = active.category.icon,
                            contentDescription = null,
                            tint = active.category.color,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(active.category.labelRes),
                            style = AppTypography.Caption.copy(
                                color = colors.textSecondary,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val formattedSlice = currency.formatMinor(active.totalMinor)
                        val sliceFontSize = when {
                            formattedSlice.length > 11 -> 13.sp
                            formattedSlice.length > 8 -> 15.sp
                            else -> 18.sp
                        }
                        Text(
                            text = formattedSlice,
                            style = AppTypography.monetary(
                                fontSize = sliceFontSize,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(active.category.color.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "${active.percentage}%",
                                style = AppTypography.LabelSmall.copy(
                                    color = active.category.color,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.total_spending),
                            style = AppTypography.Caption.copy(
                                color = colors.textSecondary,
                            ),
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val formattedTotal = currency.formatMinor(totalMinor)
                        val totalFontSize = when {
                            formattedTotal.length > 11 -> 13.sp
                            formattedTotal.length > 8 -> 16.sp
                            else -> 19.sp
                        }
                        Text(
                            text = formattedTotal,
                            style = AppTypography.monetary(
                                fontSize = totalFontSize,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.insights_tap_slice_hint),
                            style = AppTypography.Caption.copy(
                                fontSize = 10.sp,
                                color = colors.textTertiary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive animated Compose Canvas Vertical Bar Chart for daily spending trend.
 */
@Composable
fun SpendingTrendBarChart(
    points: List<DailySpendingPoint>,
    currency: Currency,
    modifier: Modifier = Modifier,
) {
    if (points.isEmpty()) return

    val colors = DenkThemeTokens.colors
    val colorScheme = MaterialTheme.colorScheme
    val defaultPeakIndex = remember(points) {
        points.indices.maxByOrNull { points[it].totalMinor } ?: 0
    }
    var selectedIndex by remember(points) { mutableIntStateOf(defaultPeakIndex) }
    var animationTriggered by remember { mutableStateOf(false) }

    LaunchedEffect(points) {
        animationTriggered = true
    }

    val barProgress by animateFloatAsState(
        targetValue = if (animationTriggered) 1f else 0f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "barChartProgress",
    )

    val currentLocale = Locale.getDefault()
    val dayFormat = remember(currentLocale) { SimpleDateFormat("d MMM", currentLocale) }
    val activePoint = points.getOrNull(selectedIndex) ?: points.last()
    val isPeakSelected = selectedIndex == defaultPeakIndex

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("spending_trend_bar_chart"),
    ) {
        // Active day readout header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = dayFormat.format(activePoint.date),
                        style = AppTypography.BodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                        ),
                    )
                    if (isPeakSelected && points.size > 1) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(colorScheme.primary.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.insights_peak_day),
                                style = AppTypography.LabelSmall.copy(
                                    color = colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.sp,
                                ),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.insights_expenses_short, activePoint.expenseCount),
                    style = AppTypography.Caption.copy(color = colors.textTertiary),
                )
            }
            Text(
                text = currency.formatMinor(activePoint.totalMinor),
                style = AppTypography.monetary(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.primary,
                ),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Canvas bars
        val primaryColor = colorScheme.primary
        val gridLineColor = colors.border.copy(alpha = 0.65f)
        val mutedBarColor = primaryColor.copy(alpha = if (colors.isDark) 0.28f else 0.22f)

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        val slotWidth = size.width.toFloat() / points.size.coerceAtLeast(1)
                        val index = (offset.x / slotWidth).toInt().coerceIn(0, points.lastIndex)
                        selectedIndex = index
                    }
                },
        ) {
            val chartHeight = size.height
            val slotWidth = size.width / points.size.coerceAtLeast(1)
            val barWidth = (slotWidth * 0.46f).coerceIn(14.dp.toPx(), 34.dp.toPx())
            val cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())

            // Subtle horizontal guide lines (top, mid, baseline)
            listOf(0.05f, 0.5f, 0.99f).forEach { yFraction ->
                val y = chartHeight * yFraction
                drawLine(
                    color = gridLineColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            points.forEachIndexed { index, point ->
                val targetHeight = (chartHeight * 0.9f * point.fractionOfMax * barProgress)
                    .coerceAtLeast(6.dp.toPx())
                val left = index * slotWidth + (slotWidth - barWidth) / 2f
                val top = chartHeight - targetHeight
                val isSelected = index == selectedIndex

                if (isSelected) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(primaryColor, primaryColor.copy(alpha = 0.72f)),
                            startY = top,
                            endY = chartHeight,
                        ),
                        topLeft = Offset(left, top),
                        size = Size(barWidth, targetHeight),
                        cornerRadius = cornerRadius,
                    )
                } else {
                    drawRoundRect(
                        color = mutedBarColor,
                        topLeft = Offset(left, top),
                        size = Size(barWidth, targetHeight),
                        cornerRadius = cornerRadius,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Interactive date labels aligned with bars
        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEachIndexed { index, point ->
                val isSelected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { selectedIndex = index },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = dayFormat.format(point.date),
                        style = AppTypography.Caption.copy(
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) colorScheme.primary else colors.textTertiary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
