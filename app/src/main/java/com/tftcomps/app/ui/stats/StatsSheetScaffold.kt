package com.tftcomps.app.ui.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Shared bottom-sheet chrome for the stats sheets (unit drawer + item
 * sheet): scrim, rounded theme-colored container, drag handle, capped
 * at 85% of the available height — 96% when opened from the overlay,
 * where the panel is shorter and the sheet needs the extra room, plus
 * a 32dp bottom spacer so content clears the panel's /// resize grip.
 *
 * Swipe-down-to-dismiss works from ANYWHERE on the sheet:
 * - The drag handle has its own detectVerticalDragGestures, so a drag
 *   starting at the top always moves the sheet immediately.
 * - A NestedScrollConnection on the sheet container cooperates with
 *   the body's verticalScroll: the body scrolls normally, and only
 *   once it is at the top do further downward drags pull the sheet
 *   down (onPostScroll); dragging back up restores the sheet before
 *   the body scrolls again (onPreScroll). Only direct user drags
 *   (NestedScrollSource.UserInput) move the sheet — fling/side-effect
 *   deltas never do, so fast-scrolling back to the top of a long list
 *   can't yank the sheet down. On release (onPreFling), the sheet
 *   dismisses past ~96dp or on a fast downward fling, and snaps back
 *   smoothly otherwise.
 *
 * Deliberately an in-hierarchy Box overlay, NOT Material 3's
 * ModalBottomSheet — that creates a separate Dialog window, which
 * crashes inside the floating OverlayService. All gesture handling
 * stays inside the Compose hierarchy, so it never interferes with the
 * overlay window's own native drag/resize views.
 */
@Composable
internal fun StatsSheetScaffold(
    onClose: () -> Unit,
    overlay: Boolean = false,
    content: @Composable () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxSheetHeight = maxHeight * if (overlay) 0.96f else 0.85f
        val density = LocalDensity.current
        val dismissPx = with(density) { 96.dp.toPx() }
        val flingDismissPx = with(density) { 600.dp.toPx() }
        val slideOutPx = with(density) { maxHeight.toPx() }
        val offsetY = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()

        val connection = remember(dismissPx, flingDismissPx, slideOutPx) {
            object : NestedScrollConnection {
                // Sheet is pulled down and the user drags back up:
                // restore the sheet to 0 before the body scrolls.
                override fun onPreScroll(
                    available: Offset, source: NestedScrollSource
                ): Offset {
                    if (offsetY.value > 0f && available.y < 0f) {
                        val take = minOf(-available.y, offsetY.value)
                        scope.launch { offsetY.snapTo(offsetY.value - take) }
                        return Offset(0f, -take)
                    }
                    return Offset.Zero
                }

                // Body is at its top and can't consume a downward
                // drag: pull the sheet down instead. User drags only —
                // fling leftovers are ignored.
                override fun onPostScroll(
                    consumed: Offset, available: Offset, source: NestedScrollSource
                ): Offset {
                    if (source == NestedScrollSource.UserInput && available.y > 0f) {
                        scope.launch { offsetY.snapTo(offsetY.value + available.y) }
                        return Offset(0f, available.y)
                    }
                    return Offset.Zero
                }

                // Release: settle — dismiss or snap back — and keep
                // the body from flinging while the sheet settles.
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (offsetY.value > 0f) {
                        if (offsetY.value > dismissPx || available.y > flingDismissPx) {
                            offsetY.animateTo(slideOutPx, tween(200))
                            onClose()
                        } else {
                            offsetY.animateTo(0f, tween(180))
                        }
                        return available
                    }
                    return Velocity.Zero
                }
            }
        }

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
                .nestedScroll(connection)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
        ) {
            // Drag handle — dragging here moves the sheet immediately,
            // even when the body is scrolled partway down. Shares the
            // same offsetY state and settle behavior as nested scroll.
            Box(
                Modifier.fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                scope.launch {
                                    if (offsetY.value > dismissPx) {
                                        offsetY.animateTo(slideOutPx, tween(200))
                                        onClose()
                                    } else {
                                        offsetY.animateTo(0f, tween(180))
                                    }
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
            // Overlay only: lift the sheet's bottom edge above the
            // panel's /// resize grip so the last row of content
            // never sits underneath it. The grip stays visible and
            // functional below the sheet.
            if (overlay) Spacer(Modifier.height(32.dp))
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
