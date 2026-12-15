package com.tftcomps.app.ui.stats


import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Stats browser: Champions / Items / Traits tabs over the same stats.json
 * that feeds the unit drawer. Opened from the Stats bottom-nav destination.
 */
@Composable
internal fun ChampionsTab(
    stats: StatsData, q: String, compact: Boolean = false,
    onOpen: (UnitEntry, UnitStats) -> Unit
) {
    var costFilter by rememberSaveable { mutableStateOf<Int?>(null) }
    val costs = remember(stats) {
        stats.units.values.map { it.cost }.distinct().sorted()
    }
    // Names shared by several variants (K/DA Akali vs True Damage
    // Akali) get their variant trait appended at display time so
    // the rows are distinguishable.
    val dupNames = remember(stats) {
        stats.units.values.groupingBy { it.name }.eachCount()
            .filter { it.value > 1 }.keys
    }
    val rows = remember(stats, q, costFilter) {
        stats.units.entries
            .filter { q.isEmpty() || it.value.name.lowercase().contains(q) }
            .filter { costFilter == null || it.value.cost == costFilter }
            .sortedWith(
                compareBy({ it.value.perf?.avg ?: Double.MAX_VALUE }, { it.value.name })
            )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Narrow (resized overlay / small screens): drop the WIN RATE
        // column so champion names keep room to stay readable.
        val narrow = maxWidth < 340.dp
        val avgW = if (narrow) 48.dp else 56.dp
        val freqW = if (narrow) 70.dp else 78.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Cost:", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                for (c in costs) {
                    val on = costFilter == c
                    Box(
                        Modifier.padding(end = 5.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (on) ringColor(c) else Color.Transparent)
                            .border(1.5.dp, ringColor(c), RoundedCornerShape(8.dp))
                            .clickable { costFilter = if (on) null else c }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            c.toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            color = if (on) Color(0xFF111111)
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            if (rows.isEmpty()) {
                EmptyNote("No champions match.")
                return@Column
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "UNIT", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "TIER", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center, modifier = Modifier.width(36.dp)
                )
                Text(
                    "AVG PLACE", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End, modifier = Modifier.width(avgW)
                )
                if (!narrow) {
                    Text(
                        "WIN RATE", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
                    )
                }
                Text(
                    "FREQUENCY", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End, modifier = Modifier.width(freqW)
                )
            }
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { "u-${it.key}" }) { (icon, u) ->
                    Column {
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    onOpen(UnitEntry(u.name, icon, emptyList(), u.cost), u)
                                }
                                .padding(horizontal = 14.dp, vertical = if (compact) 5.dp else 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(36.dp).clip(RoundedCornerShape(7.dp))
                                        .border(
                                            2.dp, ringColor(u.cost),
                                            RoundedCornerShape(7.dp)
                                        )
                                ) {
                                    AssetImage(unitPath(icon), Modifier.fillMaxSize())
                                }
                                Spacer(Modifier.width(8.dp))
                                val variant = u.traits.lastOrNull()?.name
                                Text(
                                    if (u.name in dupNames && variant != null) "${u.name} ($variant)" else u.name,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                Modifier.width(36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (u.tier != null) {
                                    Box(
                                        Modifier.clip(RoundedCornerShape(6.dp))
                                            .background(unitTierColor(u.tier))
                                            .padding(horizontal = 7.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            u.tier, fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFF14161C)
                                        )
                                    }
                                }
                            }
                            if (u.perf != null) {
                                Text(
                                    String.format(Locale.US, "%.2f", u.perf.avg),
                                    fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                                    color = avgColor(u.perf.avg), textAlign = TextAlign.End,
                                    modifier = Modifier.width(avgW)
                                )
                                if (!narrow) {
                                    Text(
                                        fmtPct(u.perf.win), fontSize = 12.5.sp,
                                        textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
                                    )
                                }
                                Column(
                                    Modifier.width(freqW),
                                    horizontalAlignment = Alignment.End
                                ) {
                                    Text(
                                        if (u.perf.games > 0) fmtGames(u.perf.games) else "—",
                                        fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        fmtPct(u.perf.pick), fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Text(
                                    "—", fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.End, modifier = Modifier.width(avgW)
                                )
                                if (!narrow) {
                                    Spacer(Modifier.width(56.dp))
                                }
                                Spacer(Modifier.width(freqW))
                            }
                        }
                        Box(
                            Modifier.fillMaxWidth().height(1.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                        )
                    }
                }
                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    }
}
