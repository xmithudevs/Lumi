package com.cxm16.lumi

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Shrinks a little while held and springs back on release. */
fun Modifier.bouncy(onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }.clickable(source, null, onClick = onClick)
}

/** Heart that pops and throws out a ring of dots when you like a song. */
@Composable
fun LikeButton(liked: Boolean, tint: Color, onToggle: () -> Unit) {
    val scope = rememberCoroutineScope()
    val burst = remember { Animatable(1f) }
    val pop = remember { Animatable(1f) }
    val haptics = LocalHapticFeedback.current
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(48.dp)) {
            val t = burst.value
            if (t < 1f) repeat(8) {
                val angle = it * Math.PI.toFloat() / 4
                val reach = size.width * (0.3f + 0.4f * t)
                drawCircle(Color(0xFFFF7A90).copy(alpha = 1 - t), 3.dp.toPx() * (1 - t), center + Offset(cos(angle) * reach, sin(angle) * reach))
            }
        }
        IconButton(onClick = {
            if (!liked) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch { burst.snapTo(0f); burst.animateTo(1f, tween(500)) }
            }
            scope.launch { pop.snapTo(0.6f); pop.animateTo(1f, spring(dampingRatio = 0.35f)) }
            onToggle()
        }) {
            Icon(
                if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like",
                Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value },
                tint = if (liked) Color(0xFFFF7A90) else tint,
            )
        }
    }
}

/** Swipe sideways past a threshold to act; the content springs back. */
fun Modifier.swipe(onLeft: (() -> Unit)?, onRight: () -> Unit, tilt: Boolean = false): Modifier = composed {
    val scope = rememberCoroutineScope()
    val x = remember { Animatable(0f) }
    val left by rememberUpdatedState(onLeft)
    val right by rememberUpdatedState(onRight)
    val haptics = LocalHapticFeedback.current
    offset { IntOffset(x.value.roundToInt(), 0) }
        .graphicsLayer { if (tilt) rotationZ = x.value / 60f }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    val moved = x.value
                    if (abs(moved) > size.width * 0.28f) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (moved > 0) right() else left?.invoke()
                    }
                    scope.launch { x.animateTo(0f, spring(dampingRatio = 0.6f)) }
                },
                onDragCancel = { scope.launch { x.animateTo(0f) } },
            ) { change, drag ->
                change.consume()
                val next = x.value + drag * 0.7f
                scope.launch { x.snapTo(if (left == null) next.coerceAtLeast(0f) else next) }
            }
        }
}
