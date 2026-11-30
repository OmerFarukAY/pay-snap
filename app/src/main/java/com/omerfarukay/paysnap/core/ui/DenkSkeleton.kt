package com.omerfarukay.paysnap.core.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun DenkSkeleton(
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp? = null,
    borderRadius: Dp = 12.dp,
    shape: Shape = RoundedCornerShape(borderRadius),
) {
    val transition = rememberInfiniteTransition(label = "denkSkeletonPulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "denkSkeletonAlpha",
    )
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHighest

    val sizedModifier = modifier
        .then(if (width != null) Modifier.width(width) else Modifier)
        .then(if (height != null) Modifier.height(height) else Modifier)

    Box(
        modifier = sizedModifier
            .clip(shape)
            .background(baseColor.copy(alpha = alpha)),
    )
}

@Composable
fun DenkSkeletonCircle(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    DenkSkeleton(
        modifier = modifier.size(size),
        shape = CircleShape,
    )
}

@Composable
fun DenkDashboardSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        DenkSkeleton(width = 80.dp, height = 28.dp, borderRadius = 14.dp)
        Spacer(modifier = Modifier.height(12.dp))
        DenkSkeleton(
            modifier = Modifier.fillMaxWidth(),
            height = 150.dp,
            borderRadius = 20.dp,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DenkSkeleton(modifier = Modifier.weight(1f), height = 38.dp, borderRadius = 10.dp)
            DenkSkeleton(modifier = Modifier.weight(1f), height = 38.dp, borderRadius = 10.dp)
            DenkSkeleton(modifier = Modifier.weight(1f), height = 38.dp, borderRadius = 10.dp)
        }
        Spacer(modifier = Modifier.height(16.dp))
        DenkSkeleton(modifier = Modifier.fillMaxWidth(), height = 44.dp, borderRadius = 10.dp)
        Spacer(modifier = Modifier.height(16.dp))
        repeat(3) {
            DenkSkeleton(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                height = 76.dp,
                borderRadius = 16.dp,
            )
        }
    }
}

@Composable
fun DenkGroupsListSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        repeat(3) {
            DenkSkeleton(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                height = 92.dp,
                borderRadius = 16.dp,
            )
        }
    }
}
