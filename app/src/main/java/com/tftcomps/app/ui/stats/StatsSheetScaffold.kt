package com.tftcomps.app.ui.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Shared bottom-sheet chrome for the stats sheets (unit drawer + item
 * sheet): scrim, rounded theme-colored container, drag handle with
 * swipe-down-to-dismiss, capped at 85% of the available height.
 *
 * Deliberately an in-hierarchy Box overlay, NOT Material 3's
 * ModalBottomSheet — that creates a separate Dialog window, which
 * crashes inside the floating OverlayService.
 */
@Composable
internal fun StatsSheetScaffold(
    onClose: () -> Unit,
    content: @Composable () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxSheetHeight = maxHeight * 0.85f
        val density = LocalDensity.current
        val dismissPx = with(density) { 96.dp.toPx() }
        val offsetY = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        // Scrim
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f))
                .clickable { onClose() }
        )
        // Sheet
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .offset { IntOffset(0, offsetY.value.roundToInt()) }
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            // Drag handle — swipe down past the threshold to dismiss,
            // release earlier and the sheet snaps back.
            Box(
                Modifier.fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    if (offsetY.value > dismissPx) onClose()
                                    else offsetY.animateTo(0f, tween(180))
                                }
                            },
                            onDragCancel = {
                                scope.launch { offsetY.animateTo(0f, tween(180)) }
                            }
                        ) { change, dragAmount ->
                            if (dragAmount != 0f) change.consume()
                            scope.launch {
                                offsetY.snapTo(
                                    (offsetY.value + dragAmount).coerceAtLeast(0f)
                                )
                            }
                        }
                    }
                    .padding(top = 8.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.width(38.dp).height(4.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
            content()
        }
    }
}

/**
 * Shared sheet close button: 38dp hit area with the 32dp visual circle
 * aligned to the END of the hit box, so the circle sits flush with the
 * sheet's right content edge (a centered circle would leave it inset
 * by half the hit-area slack, misaligned with the cards below).
 * The glyph is the Material Close vector icon, centered by the Icon
 * composable — no font padding can shift it.
 */
@Composable
internal fun SheetCloseButton(onClose: () -> Unit) {
    Box(
        Modifier.size(38.dp).clickable { onClose() },
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Close, "Close", Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Small muted column header used by the sheet tables. */
@Composable
internal fun SheetHead(text: String, modifier: Modifier) {
    Text(
        text, fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.End,
        modifier = modifier
    )
}
