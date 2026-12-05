package com.tftcomps.app.ui.guide


import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------- Guide screen (main app + expanded overlay share this) ----------
@Composable
internal fun FlowTiles(
    units: List<UnitEntry>,
    size: androidx.compose.ui.unit.Dp,
    onUnit: ((UnitEntry) -> Unit)? = null
) {
    // Width-aware flow: as many tiles per row as fit (max 5), so the
    // rows reflow to 4/3/2 per row when the overlay panel is resized
    // narrow instead of clipping at the edges.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 6.dp
        val cols = ((maxWidth + gap) / (size + gap)).toInt().coerceIn(1, 5)
        Column {
            units.chunked(cols).forEach { rowUnits ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                    Spacer(Modifier.weight(1f))
                    rowUnits.forEach { e ->
                        if (onUnit != null) {
                            Box(Modifier.clickable { onUnit(e) }) { UnitTile(e, size) }
                        } else {
                            UnitTile(e, size)
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun MiniBar(
    data: CompData,
    name: String,
    tier: String,
    slug: String,
    onExpand: () -> Unit,
    onCopy: (String) -> Unit,
    onList: () -> Unit,
    onDock: () -> Unit,
    onStop: () -> Unit
) {
    val guide = data.guides[slug]
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TierBadge(tier, 22.dp)
            Spacer(Modifier.width(7.dp))
            Text(
                name, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).clickable { onExpand() }
            )
            if (guide?.play != null) {
                Spacer(Modifier.width(7.dp))
                PlayChip(guide.play)
            }
            Spacer(Modifier.weight(1f))
            MiniButton(onClick = onExpand) {
                Icon(AppIcons.Expand, "Expand guide", Modifier.size(14.dp))
            }
            val tc = guide?.teamcode
            if (tc != null) {
                MiniButton(onClick = { onCopy(tc) }) {
                    Icon(AppIcons.Copy, "Copy team code", Modifier.size(13.dp))
                }
            }
            MiniButton(onClick = onList) {
                Icon(Icons.Filled.List, "Comp list", Modifier.size(15.dp))
            }
            MiniButton(onClick = onDock) {
                Icon(AppIcons.Minus, "Dock panel", Modifier.size(14.dp))
            }
            MiniButton(onClick = onStop) {
                Icon(Icons.Filled.Close, "Close panel", Modifier.size(14.dp))
            }
        }
        if (guide != null && guide.board.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                guide.board.forEach { e ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                        HexUnit(unitPath(e.icon), e.cost, 24.dp)
                        if (e.items.isNotEmpty()) {
                            // Item build: the unit's items fanned across
                            // the bottom of its hex, like the comp rows.
                            Row(
                                Modifier.align(Alignment.BottomCenter)
                                    .offset(y = 4.dp),
                                horizontalArrangement =
                                    Arrangement.spacedBy((-3).dp)
                            ) {
                                e.items.forEach { item ->
                                    AssetImage(
                                        itemPath(item),
                                        Modifier.size(10.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .border(
                                                0.75.dp, Color(0xFF0B0C0E),
                                                RoundedCornerShape(3.dp)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    // 38dp hit area around the 28dp visual circle — the mini bar is
    // used mid-game, where missed taps are costly. The circle aligns
    // to the end of its hit box so the last button sits flush with
    // the bar's right edge (and spacing stays uniform across the row).
    Box(
        Modifier.padding(start = 2.dp).size(38.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.CenterEnd
    ) {
        Box(
            Modifier.size(28.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) { content() }
    }
}
