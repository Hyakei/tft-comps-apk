package com.tftcomps.app

import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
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
 * that feeds the unit drawer. Opened from the main header's chart button.
 */
@Composable
fun StatsScreen(stats: StatsData, onBack: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var drawer by remember { mutableStateOf<Pair<UnitEntry, UnitStats>?>(null) }
    var itemSheet by remember { mutableStateOf<ItemStat?>(null) }
    BackHandler(enabled = drawer != null || itemSheet != null) {
        if (itemSheet != null) itemSheet = null else drawer = null
    }
    val q = query.trim().lowercase()

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            // Header
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(34.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.Back, "Back", Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "Stats", fontSize = 19.sp, fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "Patch ${stats.patch} · Platinum+ · MetaTFT",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // Tabs
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                listOf("Champions", "Items", "Traits").forEachIndexed { i, label ->
                    val on = tab == i
                    Box(
                        Modifier.weight(1f)
                            .padding(end = if (i < 2) 6.dp else 0.dp)
                            .clip(CircleShape)
                            .background(
                                if (on) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable { tab = i }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                            color = if (on) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            // Search
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.Search, null, Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            when (tab) {
                                0 -> "Search a champion…"
                                1 -> "Search an item…"
                                else -> "Search a trait…"
                            },
                            fontSize = 14.sp
                        )
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            when (tab) {
                0 -> ChampionsTab(stats, q) { entry, unit -> drawer = entry to unit }
                1 -> ItemsTab(stats, q) { itemSheet = it }
                else -> TraitsTab(stats, q)
            }
        }
        val dr = drawer
        if (dr != null) {
            UnitStatsSheet(dr.first, dr.second, stats.patch) { drawer = null }
        }
        val ish = itemSheet
        if (ish != null) {
            ItemStatsSheet(ish, stats, onClose = { itemSheet = null }) { entry, unit ->
                itemSheet = null
                drawer = entry to unit
            }
        }
    }
}

@Composable
private fun ChampionsTab(
    stats: StatsData, q: String,
    onOpen: (UnitEntry, UnitStats) -> Unit
) {
    var costFilter by remember { mutableStateOf<Int?>(null) }
    val costs = remember(stats) {
        stats.units.values.map { it.cost }.distinct().sorted()
    }
    val rows = remember(stats, q, costFilter) {
        stats.units.entries
            .filter { q.isEmpty() || it.value.name.lowercase().contains(q) }
            .filter { costFilter == null || it.value.cost == costFilter }
            .sortedWith(
                compareBy({ it.value.perf?.avg ?: Double.MAX_VALUE }, { it.value.name })
            )
    }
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
                textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
            )
            Text(
                "WIN RATE", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
            )
            Text(
                "FREQUENCY", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(78.dp)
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
                            .padding(horizontal = 14.dp, vertical = 7.dp),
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
                            Text(
                                u.name, fontSize = 12.5.sp,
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
                                modifier = Modifier.width(56.dp)
                            )
                            Text(
                                fmtPct(u.perf.win), fontSize = 12.5.sp,
                                textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
                            )
                            Column(
                                Modifier.width(78.dp),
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
                                textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
                            )
                            Spacer(Modifier.width(56.dp))
                            Spacer(Modifier.width(78.dp))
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

private fun itemTier(delta: Double): String = when {
    delta <= -0.25 -> "S"
    delta <= -0.15 -> "A"
    delta <= -0.05 -> "B"
    delta <= 0.05 -> "C"
    else -> "D"
}

@Composable
private fun ItemsTab(stats: StatsData, q: String, onOpen: (ItemStat) -> Unit) {
    var typeFilter by remember { mutableStateOf("all") }
    val rows = remember(stats, q, typeFilter) {
        stats.items
            .filter { q.isEmpty() || it.name.lowercase().contains(q) }
            .filter { typeFilter == "all" || it.type == typeFilter }
            .sortedWith(compareBy({ it.delta ?: Double.MAX_VALUE }, { it.name }))
    }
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
                "ITEM", fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                "TIER", fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.width(32.dp)
            )
            Text(
                "AVG PLACE", fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(48.dp)
            )
            Text(
                "PLACE Δ", fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(52.dp)
            )
            Text(
                "WIN RATE", fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(52.dp)
            )
            Text(
                "FREQUENCY", fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(70.dp)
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
                            .padding(horizontal = 14.dp, vertical = 7.dp),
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
                                item.name, fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            Modifier.width(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (item.delta != null) {
                                Box(
                                    Modifier.clip(RoundedCornerShape(6.dp))
                                        .background(unitTierColor(itemTier(item.delta)))
                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        itemTier(item.delta), fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF14161C)
                                    )
                                }
                            }
                        }
                        Text(
                            String.format(Locale.US, "%.2f", item.avg),
                            fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                            color = avgColor(item.avg), textAlign = TextAlign.End,
                            modifier = Modifier.width(48.dp)
                        )
                        if (item.delta != null) {
                            Text(
                                fmtDelta(item.delta), fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = deltaColor(item.delta),
                                textAlign = TextAlign.End, modifier = Modifier.width(52.dp)
                            )
                        } else {
                            Text(
                                "—", fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End, modifier = Modifier.width(52.dp)
                            )
                        }
                        Text(
                            fmtPct(item.win), fontSize = 12.sp,
                            textAlign = TextAlign.End, modifier = Modifier.width(52.dp)
                        )
                        Column(
                            Modifier.width(70.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                fmtGames(item.games), fontSize = 12.sp,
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

private data class TraitRow(
    val api: String, val label: String,
    val avg: Double, val win: Double, val pick: Double, val games: Int
)

private fun traitTier(avg: Double): String = when {
    avg <= 3.50 -> "S"
    avg <= 4.00 -> "A"
    avg <= 4.50 -> "B"
    avg <= 5.00 -> "C"
    else -> "D"
}

@Composable
private fun TraitsTab(stats: StatsData, q: String) {
    var byLevel by remember { mutableStateOf(true) }
    val rows = remember(stats, q, byLevel) {
        val filtered = stats.traits.filter {
            q.isEmpty() || it.name.lowercase().contains(q)
        }
        if (byLevel) {
            filtered.map {
                TraitRow(it.api, "${it.level} ${it.name}", it.avg, it.win, it.pick, it.games)
            }.sortedBy { it.avg }
        } else {
            filtered.groupBy { it.api }.values.map { levels ->
                val games = levels.sumOf { it.games }
                TraitRow(
                    api = levels.first().api,
                    label = levels.first().name,
                    avg = levels.sumOf { it.avg * it.games } / games,
                    win = levels.sumOf { it.win * it.games } / games,
                    pick = levels.sumOf { it.pick },
                    games = games
                )
            }.sortedBy { it.avg }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 6.dp)) {
            for ((mode, label) in listOf(false to "Overall", true to "by Level")) {
                val on = byLevel == mode
                Box(
                    Modifier.weight(1f)
                        .padding(end = if (!mode) 6.dp else 0.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (on) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable { byLevel = mode }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                        color = if (on) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (rows.isEmpty()) {
            EmptyNote("No trait data yet — it arrives with the next stats sync.")
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "TRAIT", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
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
                textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
            )
            Text(
                "WIN RATE", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
            )
            Text(
                "FREQUENCY", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End, modifier = Modifier.width(78.dp)
            )
        }
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(rows, key = { "t-${it.api}-${it.label}" }) { t ->
                Column {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(32.dp).clip(HexShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                AssetImage(traitPath(t.api), Modifier.size(21.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                t.label, fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box(
                            Modifier.width(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.clip(RoundedCornerShape(6.dp))
                                    .background(unitTierColor(traitTier(t.avg)))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    traitTier(t.avg), fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF14161C)
                                )
                            }
                        }
                        Text(
                            String.format(Locale.US, "%.2f", t.avg),
                            fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                            color = avgColor(t.avg), textAlign = TextAlign.End,
                            modifier = Modifier.width(56.dp)
                        )
                        Text(
                            fmtPct(t.win), fontSize = 12.5.sp,
                            textAlign = TextAlign.End, modifier = Modifier.width(56.dp)
                        )
                        Column(
                            Modifier.width(78.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                fmtGames(t.games), fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                fmtPct(t.pick), fontSize = 10.5.sp,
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

/**
 * Item detail sheet: the item's overall performance plus the units that
 * use it best (from each unit's best-items data, best place-delta first).
 * Tapping a unit opens that unit's stats drawer.
 */
@Composable
fun ItemStatsSheet(
    item: ItemStat, stats: StatsData, onClose: () -> Unit,
    onOpenUnit: (UnitEntry, UnitStats) -> Unit
) {
    val bestUnits = remember(item, stats) {
        stats.units.entries.flatMap { (icon, u) ->
            u.items.filter { it.api == item.api }
                .map { Triple(icon, u, it) }
        }.sortedWith(compareBy({ it.third.delta }, { -it.third.play }))
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().background(Color(0xB3000000))
                .clickable { onClose() }
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(Color(0xFF101014))
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.width(38.dp).height(4.dp).clip(CircleShape)
                        .background(Color(0xFF3A3F47))
                )
            }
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
                    Column(Modifier.weight(1f, fill = false)) {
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
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.size(28.dp).clip(CircleShape)
                            .background(Color(0xFF262B33))
                            .clickable { onClose() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Close, null, Modifier.size(15.dp), tint = Color(0xFFCFD4DE))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF18181B))
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                ) {
                    Text(
                        "PERFORMANCE", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFF9AA0A8), modifier = Modifier.padding(start = 8.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth()) {
                        PerfCell(
                            String.format(Locale.US, "%.2f", item.avg), "AVG PLACE",
                            avgColor(item.avg), Modifier.weight(1f)
                        )
                        PerfCell(fmtPct(item.top4), "TOP 4", Color.White, Modifier.weight(1f))
                        PerfCell(fmtPct(item.win), "WIN", Color.White, Modifier.weight(1f))
                        PerfCell(fmtGames(item.games), "GAMES", Color.White, Modifier.weight(1f))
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
                            "UNIT", fontSize = 10.sp, color = Color(0xFF9AA0A8),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "AVG", fontSize = 10.sp, color = Color(0xFF9AA0A8),
                            textAlign = TextAlign.End, modifier = Modifier.width(40.dp)
                        )
                        Text(
                            "DELTA", fontSize = 10.sp, color = Color(0xFF9AA0A8),
                            textAlign = TextAlign.End, modifier = Modifier.width(52.dp)
                        )
                        Text(
                            "PLAY RATE", fontSize = 10.sp, color = Color(0xFF9AA0A8),
                            textAlign = TextAlign.End, modifier = Modifier.width(62.dp)
                        )
                    }
                    bestUnits.forEach { (icon, u, ui) ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 5.dp)
                                .clickable {
                                    onOpenUnit(UnitEntry(u.name, icon, emptyList(), u.cost), u)
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HexUnit(unitPath(icon), u.cost, 34.dp)
                                Spacer(Modifier.width(9.dp))
                                Text(
                                    u.name, fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                String.format(Locale.US, "%.2f", ui.avg), fontSize = 13.sp,
                                textAlign = TextAlign.End, modifier = Modifier.width(40.dp)
                            )
                            Text(
                                fmtDelta(ui.delta), fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (ui.delta < 0) Color(0xFF4ADE80)
                                else Color(0xFFF87171),
                                textAlign = TextAlign.End, modifier = Modifier.width(52.dp)
                            )
                            Text(
                                fmtPct(ui.play), fontSize = 12.5.sp,
                                textAlign = TextAlign.End, modifier = Modifier.width(62.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Item & unit stats: MetaTFT · Platinum+ · Patch ${stats.patch}",
                    fontSize = 10.5.sp, color = Color(0xFF6B7280)
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun EmptyNote(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text, fontSize = 13.sp, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
