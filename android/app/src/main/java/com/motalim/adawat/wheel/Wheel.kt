package com.motalim.adawat.wheel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.motalim.adawat.core.L10n
import com.motalim.adawat.core.Operation
import com.motalim.adawat.ui.Look
import com.motalim.adawat.ui.iconText

/**
 * The wheel. Tap a petal, or press anywhere on the wheel and slide to a petal and let go, as the desktop wheel works with a drag.
 * The centre label names the petal under the finger, and a tap on it switches between Convert, Tools and Actions.
 */
@Composable
fun Wheel(
    operations: List<Operation>,
    centerText: String,
    modifier: Modifier = Modifier,
    size: Dp = 300.dp,
    enabled: Boolean = true,
    initiallyHovered: Int? = null,
    onChoose: (Operation) -> Unit = {},
    onCenter: () -> Unit = {},
) {
    val ids = remember(operations) { operations.map { it.id } }
    var hovered by remember(ids, enabled, size, initiallyHovered) { mutableStateOf(initiallyHovered) }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scale = with(density) { size.toPx() } / WheelGeometry.SIZE
    val count = operations.size
    val shapes = remember { mutableMapOf<Int, List<Path>>() }
    val petals = shapes.getOrPut(count) { List(count) { WheelGeometry.petal(it, count) } }
    val disc = remember {
        Path().apply {
            fillType = PathFillType.EvenOdd
            val c = Offset(WheelGeometry.SIZE / 2, WheelGeometry.SIZE / 2)
            addOval(androidx.compose.ui.geometry.Rect(c, WheelGeometry.OUTER_RADIUS + 6.5f))
            addOval(androidx.compose.ui.geometry.Rect(c, WheelGeometry.INNER_RADIUS - 6f))
        }
    }
    val choose by rememberUpdatedState(onChoose)
    val center by rememberUpdatedState(onCenter)
    val ops by rememberUpdatedState(operations)

    fun setHovered(index: Int?) {
        if (index == hovered) return
        hovered = index
        if (index != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }

    // Petals sit by angle; mirroring for Arabic would swap them with their touch zones.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier
                .size(size)
                .semantics(mergeDescendants = true) {
                    if (enabled) {
                        contentDescription = centerText
                        onClick { center(); true }
                        customActions = operations.map { op ->
                            CustomAccessibilityAction(L10n.t(op.title)) { choose(op); true }
                        }
                    }
                }
                .pointerInput(enabled, ids, scale) {
                    if (!enabled) return@pointerInput
                    try {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            val start = down.position / scale
                            val startedInCenter = WheelGeometry.isCenter(start)
                            setHovered(WheelGeometry.index(start, ops.size))
                            var end = start
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || change.isConsumed || event.changes.size > 1) {
                                    hovered = null
                                    return@awaitEachGesture
                                }
                                end = change.position / scale
                                // The lift is the wheel's too, or the screen behind would take it as a tap outside.
                                change.consume()
                                if (!change.pressed) break
                                setHovered(WheelGeometry.index(end, ops.size))
                            }
                            val index = WheelGeometry.index(end, ops.size)
                            hovered = null
                            when {
                                index != null && index < ops.size -> choose(ops[index])
                                startedInCenter && WheelGeometry.isCenter(end) -> center()
                            }
                        }
                    } finally { hovered = null }
                },
        ) {
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                withTransform({ scale(scale, scale, Offset.Zero) }) {
                    // Opaque, stationary paths keep the hub and adjacent sectors stable during drag.
                    drawPath(disc, Look.Disc)
                    drawPath(disc, Look.PetalStroke, style = Stroke(1f))
                    for (petal in petals) {
                        drawPath(petal, Look.PetalFill)
                        drawPath(petal, Look.PetalStroke, style = Stroke(1f))
                    }
                }
            }
            // Reading the pointer here only invalidates the active sector, not the static dial.
            Canvas(Modifier.fillMaxSize().graphicsLayer()) {
                val active = hovered?.let { petals.getOrNull(it) } ?: return@Canvas
                withTransform({ scale(scale, scale, Offset.Zero) }) {
                    drawPath(active, Look.Accent)
                    drawPath(active, Color(0xFFFF7796), style = Stroke(1f))
                }
            }
            Layout(
                content = { operations.forEach { op -> PetalLabel(op, count, scale) } },
                modifier = Modifier.fillMaxSize(),
            ) { measurables, constraints ->
                val placeables = measurables.map { it.measure(Constraints()) }
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeables.forEachIndexed { index, placeable ->
                        val position = WheelGeometry.position(index, count) * scale
                        placeable.place((position.x - placeable.width / 2).toInt(), (position.y - placeable.height / 2).toInt())
                    }
                }
            }
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(size * .268f)
                    .background(Look.WheelSurface, RoundedCornerShape(50))
                    .border(1.dp, Look.PetalStroke, RoundedCornerShape(50))
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                HubLabel(centerText, scale) { hovered?.let { operations.getOrNull(it) } }
            }
        }
    }
}


@Composable
private fun HubLabel(centerText: String, scale: Float, selection: () -> Operation?) {
    val density = LocalDensity.current
    val current = selection()
    val isTool = current != null && current.badge == null
    val px = scale / density.density
    Text(
        text = current?.wheelLabel ?: centerText,
        color = Look.WheelInk,
        fontFamily = Look.font,
        fontSize = with(density) { ((if (isTool || current == null) 10.5f else 13f) * px).dp.toSp() },
        fontWeight = if (isTool || current == null) FontWeight.SemiBold else FontWeight.Medium,
        textAlign = TextAlign.Center,
        style = TextStyle(textDirection = labelDirection()),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = (64 * px).dp),
    )
}

/** The wheel itself is laid out left to right, but its words read in the app's language. */
private fun labelDirection() = if (L10n.isRightToLeft) TextDirection.Rtl else TextDirection.Ltr

@Composable
private fun PetalLabel(operation: Operation, count: Int, scale: Float) {
    val density = LocalDensity.current
    val px = scale / density.density
    fun sp(units: Float) = with(density) { (units * px).dp.toSp() }
    val color = Look.WheelInk
    val badge = operation.badge
    if (badge != null) {
        Text(badge.uppercase(), color = color, fontSize = sp(if (count > 8) 12.5f else 14.5f), fontWeight = FontWeight.SemiBold, maxLines = 1)
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(iconText(operation.icon), color = color, fontFamily = Look.Icons, fontSize = sp(if (count > 9) 15f else 19f), maxLines = 1)
        Text(
            operation.wheelLabel, color = color, fontFamily = Look.font, fontWeight = FontWeight.SemiBold, fontSize = sp(if (count > 9) 8.5f else 9.5f),
            style = TextStyle(textDirection = labelDirection()),
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = ((if(count > 9) 47 else 67) * px).dp).padding(top = (1 * px).dp),
        )
    }
}
