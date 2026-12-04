package com.tftcomps.app

import java.util.Locale
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
    BackHandler(enabled = drawer != null) { drawer = null }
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
                1 -> ItemsTab(stats, q)
                else -> TraitsTab(stats, q)
            }
        }
        val dr = drawer
        if (dr != null) {
            UnitStatsSheet(dr.first, dr.second, stats.patch) { drawer = null }
        }
    }
}

@Composable
private fun ChampionsTab(
    stats: StatsData, q: String,
    onOpen: (UnitEntry, UnitStats) -> Unit
) {
    val groups = remember(stats, q) {
        stats.units.entries
            .filter { q.isEmpty() || it.value.name.lowercase().contains(q) }
            .groupBy { it.value.cost }
            .toSortedMap()
            .mapValues { (_, v) ->
                v.sortedByDescending { it.value.perf?.pick ?: -1.0 }
            }
    }
    if (groups.isEmpty()) {
        EmptyNote("No champions match.")
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        for ((cost, entries) in groups) {
            item(key = "cost-$cost") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .background(Color(0xFFEAB308)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            cost.toString(), fontSize = 12.sp,
                            fontWeight = FontWeight.Bold, color = Color(0xFF111111)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Cost $cost", fontSize = 14.5.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${entries.size} champion${if (entries.size == 1) "" else "s"}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(entries, key = { "u-${it.key}" }) { (icon, u) ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable {
                            onOpen(UnitEntry(u.name, icon, emptyList(), u.cost), u)
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HexUnit(unitPath(icon), u.cost, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            u.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            u.traits.joinToString(" · ") { it.name },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (u.perf != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                String.format(Locale.US, "%.2f", u.perf.avg),
                                fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                color = avgColor(u.perf.avg)
                            )
                            Text(
                                "Top4 ${fmtPct(u.perf.top4)} · Pick ${fmtPct(u.perf.pick)}",
                                fontSize = 10.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun ItemsTab(stats: StatsData, q: String) {
    val rows = remember(stats, q) {
        stats.items.filter { q.isEmpty() || it.name.lowercase().contains(q) }
    }
    if (rows.isEmpty()) {
        EmptyNote("No item data yet — it arrives with the next stats sync.")
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        items(rows, key = { "i-${it.api}" }) { item ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(36.dp).clip(RoundedHexShape)
                        .background(Color(0xFF7E22CE)),
                    contentAlignment = Alignment.Center
                ) {
                    AssetImage(
                        itemPath(item.api),
                        Modifier.fillMaxSize(0.80f).clip(RoundedHexShape)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        item.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (item.bonus.isNotEmpty()) {
                        Text(
                            item.bonus, fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        String.format(Locale.US, "%.2f", item.avg),
                        fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = avgColor(item.avg)
                    )
                    Text(
                        "Top4 ${fmtPct(item.top4)} · Win ${fmtPct(item.win)}",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item { Spacer(Modifier.height(14.dp)) }
    }
}

@Composable
private fun TraitsTab(stats: StatsData, q: String) {
    val rows = remember(stats, q) {
        stats.traits.filter { q.isEmpty() || it.name.lowercase().contains(q) }
    }
    if (rows.isEmpty()) {
        EmptyNote("No trait data yet — it arrives with the next stats sync.")
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        items(rows, key = { "t-${it.api}-${it.level}" }) { t ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(36.dp).clip(HexShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    AssetImage(traitPath(t.api), Modifier.size(23.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        t.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "Star level ${t.level} · ${fmtGames(t.games)} games",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        String.format(Locale.US, "%.2f", t.avg),
                        fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = avgColor(t.avg)
                    )
                    Text(
                        "Top4 ${fmtPct(t.top4)} · Win ${fmtPct(t.win)} · Pick ${fmtPct(t.pick)}",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End
                    )
                }
            }
        }
        item { Spacer(Modifier.height(14.dp)) }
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
