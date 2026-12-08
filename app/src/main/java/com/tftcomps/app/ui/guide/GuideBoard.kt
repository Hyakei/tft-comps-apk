package com.tftcomps.app.ui.guide


import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// ---------- Guide screen (main app + expanded overlay share this) ----------
@Composable
internal fun PositioningBoard(guide: Guide, onUnit: (UnitEntry) -> Unit = {}) {
    val ctx = LocalContext.current
    var namesOn by remember { mutableStateOf(Prefs.boardNames(ctx)) }
    val unlockNames = remember(guide) { guide.unlock.map { it.name }.toSet() }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.weight(1f))
        Text("Show names", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(8.dp))
        Switch(checked = namesOn, onCheckedChange = {
            namesOn = it
            // Persist like the Settings toggle, so the choice survives
            // leaving the guide instead of resetting to the default.
            Prefs.set(ctx, Prefs.BOARD_NAMES, it)
        })
        Spacer(Modifier.weight(1f))
    }
    // The board sits on its own near-black panel, like the site.
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF121212)).padding(10.dp)
    ) {
        // Board geometry from the site's formulas:
        //   H = W x 1.1547, gap G = 0.11W, column pitch = W + G,
        //   even-row offset = half the column pitch,
        //   row pitch = 0.75H + 0.866G (rows pulled up -0.25H + 0.866G).
        // Total span of an offset row: 0.5(W+G) + 7W + 6G = 8.215W.
        // The divisor reserves a small inset on both sides for the item
        // fans, which hug the bottom diagonals and spill sideways past
        // the outer hexes — outside the board background in narrow
        // (overlay portrait) panels.
        val w = maxWidth / 8.535f
        val fanInset = w * 0.16f
        val h = w * 1.155f
        val g = w * 0.11f
        val colPitch = w + g
        val rowPitch = h * 0.75f + g * 0.866f
        Box(
            Modifier.fillMaxWidth()
                .height(h + rowPitch * (guide.pos.size - 1) + h * 0.22f)
        ) {
            // Bottom row first, so upper rows (and their item fans) draw
            // on top where the rows interlock.
            guide.pos.indices.reversed().forEach { r ->
                val row = guide.pos[r]
                Row(
                    Modifier.offset(
                        x = fanInset + if (r % 2 == 1) colPitch / 2 else 0.dp,
                        y = rowPitch * r
                    )
                ) {
                    row.forEach { cell ->
                        Box(Modifier.width(colPitch)) {
                            if (cell == null) {
                                // Empty hex: solid fill, no outline.
                                Box(
                                    Modifier.width(w).height(h)
                                        .clip(RoundedHexShape)
                                        .background(Color(0xFF262629))
                                )
                            } else {
                                Box(
                                    Modifier.width(w).height(h)
                                        .clickable { onUnit(cell) }
                                ) {
                                    HexUnit(
                                        unitPath(cell.icon), cell.cost, w,
                                        shape = RoundedHexShape, inner = 0.93f
                                    )
                                    // Vignette over the portrait's lower
                                    // half, under the name.
                                    Box(
                                        Modifier.align(Alignment.Center)
                                            .size(w * 0.93f, h * 0.93f)
                                            .clip(RoundedHexShape)
                                            .background(
                                                Brush.verticalGradient(
                                                    colorStops = arrayOf(
                                                        0f to Color.Transparent,
                                                        0.45f to Color.Transparent,
                                                        0.7525f to Color(0x33000000),
                                                        1f to Color(0xBF000000)
                                                    )
                                                )
                                            )
                                    )
                                    if (cell.items.isNotEmpty()) {
                                        // Round items along the bottom perimeter
                                        // (like Academy's board): 1 centered on
                                        // the bottom vertex, 2 touching side by
                                        // side under it, 3 spread along both
                                        // lower edges. Border = unit cost color.
                                        val iw = w * 0.36f
                                        val sideY = iw * 0.5f - h * 0.12f
                                        val placed = when (cell.items.size) {
                                            1 -> listOf(
                                                Triple(cell.items[0], 0.dp, iw * 0.5f)
                                            )
                                            2 -> listOf(
                                                Triple(cell.items[0], -(w * 0.17f), iw * 0.5f),
                                                Triple(cell.items[1], w * 0.17f, iw * 0.5f)
                                            )
                                            else -> listOf(
                                                Triple(cell.items[0], -(w * 0.33f), sideY),
                                                Triple(cell.items[1], 0.dp, iw * 0.5f),
                                                Triple(cell.items[2], w * 0.33f, sideY)
                                            )
                                        }
                                        placed.forEach { (api, xo, yo) ->
                                            Box(
                                                Modifier.align(Alignment.BottomCenter)
                                                    .offset(x = xo, y = yo)
                                                    .size(iw).clip(CircleShape)
                                                    .background(ringColor(cell.cost)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AssetImage(
                                                    itemPath(api),
                                                    Modifier.fillMaxSize(0.84f)
                                                        .clip(CircleShape)
                                                )
                                            }
                                        }
                                    }
                                    if (namesOn) {
                                        Text(
                                            cell.name,
                                            fontSize = with(LocalDensity.current) {
                                                (w * if (cell.name.length >= 7) 0.19f else 0.24f).toSp()
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = (-0.02f).em,
                                            color = Color.White,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(
                                                shadow = Shadow(
                                                    Color.Black.copy(alpha = 0.95f),
                                                    Offset(0f, 1.5f), 4f
                                                )
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                                .padding(horizontal = 2.dp)
                                                .align(Alignment.Center)
                                                .offset(y = h * 0.08f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Unlock badges last, on top of every row: rows interlock, so
            // a badge drawn inside its hex (protruding past the top-right
            // corner) gets covered by the hex above it. Same position and
            // styling as HexUnit's badge, scaled to the board hexes.
            val badgeSize = (w * 0.48f).coerceIn(15.dp, 18.dp)
            guide.pos.forEachIndexed { r, row ->
                row.forEachIndexed { c, cell ->
                    if (cell != null && unlockNames.contains(cell.name)) {
                        val cellX = fanInset +
                            (if (r % 2 == 1) colPitch / 2 else 0.dp) + colPitch * c
                        Box(
                            Modifier.offset(
                                x = cellX + w - badgeSize + 2.dp,
                                y = rowPitch * r - 2.dp
                            ).size(badgeSize).clip(CircleShape).background(Gold),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Lock, null,
                                Modifier.size(badgeSize * 0.58f),
                                tint = Color(0xFF0D0F16)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The site's tips arrive as simple <h4>/<p> HTML; render them natively. */
