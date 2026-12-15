package com.tftcomps.app.ui.stats


import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
internal fun ItemsTab(
    stats: StatsData, q: String, compact: Boolean = false,
    onOpen: (ItemStat) -> Unit
) {
    var typeFilter by rememberSaveable { mutableStateOf("all") }
    val rows = remember(stats, q, typeFilter) {
        stats.items
            .filter { q.isEmpty() || it.name.lowercase().contains(q) }
            .filter { typeFilter == "all" || it.type == typeFilter }
            .sortedWith(compareBy({ it.avg }, { it.name }))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Narrow (resized overlay / small screens): drop the WIN RATE
        // column so item names keep room to stay readable.
        val narrow = maxWidth < 340.dp
        val avgW = if (narrow) 48.dp else 56.dp
        val freqW = if (narrow) 70.dp else 78.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Type:", fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                for ((key, label) in listOf(
                    "all" to "All", "regular" to "Regular", "emblem" to "Emblem",
                    "artifact" to "Artifact", "radiant" to "Radiant"
                )) {
                    val on = typeFilter == key
                    Box(
                        Modifier.padding(end = 5.dp)
                            .clip(CircleShape)
                            .background(
                                if (on) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable { typeFilter = key }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                            color = if (on) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (rows.isEmpty()) {
                EmptyNote("No item data yet — it arrives with the next stats sync.")
                return@Column
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "ITEM", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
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
                items(rows, key = { "i-${it.api}" }) { item ->
                    Column {
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { onOpen(item) }
                                .padding(horizontal = 14.dp, vertical = if (compact) 5.dp else 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(30.dp).clip(RoundedHexShape)
                                        .background(Color(0xFF7E22CE)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AssetImage(
                                        itemPath(item.api),
                                        Modifier.fillMaxSize(0.80f).clip(RoundedHexShape)
                                    )
                                }
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    item.name, fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                String.format(Locale.US, "%.2f", item.avg),
                                fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                                color = avgColor(item.avg), textAlign = TextAlign.End,
                                modifier = Modifier.width(avgW)
                            )
                            if (!narrow) {
                                Text(
                                    fmtPct(item.win), fontSize = 12.5.sp,
                                    textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
                                )
                            }
                            Column(
                                Modifier.width(freqW),
                                horizontalAlignment = Alignment.End
                            ) {
                                Text(
                                    fmtGames(item.games), fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    fmtPct(item.pick), fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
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

@Composable
fun ItemStatsSheet(
    item: ItemStat, stats: StatsData,
    overlay: Boolean = false, onClose: () -> Unit,
    onOpenUnit: (UnitEntry, UnitStats) -> Unit
) {
    // overlay sits before the lambdas on purpose: the trailing
    // lambda at every call site is onOpenUnit, and it must stay
    // the last parameter or Kotlin binds it to overlay instead.
    val bestUnits = remember(item, stats) {
        if (item.holders.isNotEmpty()) {
            // Precomputed by the sync from ALL unit×item pairs
            // (MetaTFT's item-page pool), ranked by place change.
            item.holders.mapNotNull { h ->
                val u = stats.units[h.unit] ?: return@mapNotNull null
                Triple(
                    h.unit, u,
                    UnitItemStat(item.api, item.name, item.bonus, h.avg, h.delta, h.play)
                )
            }
        } else {
            // Older cached stats.json: derive from the per-unit
            // best-items lists, as before.
            stats.units.entries.flatMap { (icon, u) ->
                u.items.filter { it.api == item.api }
                    .map { Triple(icon, u, it) }
            }.sortedWith(compareBy({ it.third.delta }, { -it.third.play }))
        }
    }
    StatsSheetScaffold(onClose = onClose, overlay = overlay) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 340.dp
            Column(
                Modifier.verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedHexShape)
                            .background(Color(0xFF7E22CE)),
                        contentAlignment = Alignment.Center
                    ) {
                        AssetImage(
                            itemPath(item.api),
                            Modifier.fillMaxSize(0.80f).clip(RoundedHexShape)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    // fill = true: the column spans all space up to the
                    // close button, so the name ellipsizes only at the
                    // true edge (a trailing weighted Spacer here used
                    // to steal half the free space, same truncation
                    // bug as the unit sheet).
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.name, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (item.bonus.isNotEmpty()) {
                            Text(
                                item.bonus, fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    SheetCloseButton(onClose)
                }
                if (item.recipe.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "RECIPE", fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        item.recipe.forEachIndexed { i, comp ->
                            if (i > 0) {
                                Text(
                                    "+", fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 5.dp)
                                )
                            }
                            Box(
                                Modifier.size(30.dp).clip(RoundedHexShape)
                                    .background(Color(0xFF7E22CE)),
                                contentAlignment = Alignment.Center
                            ) {
                                AssetImage(
                                    itemPath(comp),
                                    Modifier.fillMaxSize(0.80f).clip(RoundedHexShape)
                                )
                            }
                        }
                    }
                }
                if (item.desc.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            item.desc, fontSize = 12.5.sp, lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                ) {
                    Text(
                        "PERFORMANCE", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        PerfCell(
                            String.format(Locale.US, "%.2f", item.avg), "AVG PLACE",
                            avgColor(item.avg), Modifier.weight(1f)
                        )
                        PerfCell(fmtPct(item.top4), "TOP 4", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                        PerfCell(fmtPct(item.win), "WIN", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                        PerfCell(fmtGames(item.games), "GAMES", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Best Units", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                if (bestUnits.isEmpty()) {
                    Text(
                        "No unit data for this item yet.",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            "UNIT", fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        SheetHead("AVG", Modifier.width(40.dp))
                        if (!narrow) {
                            SheetHead("DELTA", Modifier.width(52.dp))
                            SheetHead("PLAY RATE", Modifier.width(62.dp))
                        }
                    }
                    bestUnits.forEach { (icon, u, ui) ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 5.dp)
                                .clickable {
                                    onOpenUnit(UnitEntry(u.name, icon, emptyList(), u.cost), u)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    HexUnit(unitPath(icon), u.cost, 34.dp)
                                    Spacer(Modifier.width(9.dp))
                                    Text(
                                        u.name, fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (narrow) {
                                    Row(Modifier.padding(top = 3.dp)) {
                                        Text(
                                            fmtDelta(ui.delta), fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = deltaColor(ui.delta)
                                        )
                                        Text(
                                            " Δ · ${fmtPct(ui.play)} play",
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Text(
                                String.format(Locale.US, "%.2f", ui.avg), fontSize = 13.sp,
                                textAlign = TextAlign.End, modifier = Modifier.width(40.dp)
                            )
                            if (!narrow) {
                                Text(
                                    fmtDelta(ui.delta), fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = deltaColor(ui.delta),
                                    textAlign = TextAlign.End, modifier = Modifier.width(52.dp)
                                )
                                Text(
                                    fmtPct(ui.play), fontSize = 12.5.sp,
                                    textAlign = TextAlign.End, modifier = Modifier.width(62.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Item & unit stats: MetaTFT · Platinum+ · Patch ${stats.patch}",
                    fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}
