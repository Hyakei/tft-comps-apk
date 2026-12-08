package com.tftcomps.app.ui.stats

import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Stats browser: Champions / Items / Traits tabs over the same stats.json
 * that feeds the unit drawer. Opened from the main header's chart button.
 */

@Composable
fun StatsScreen(stats: StatsData, onBack: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var tab by remember { mutableStateOf(0) }
    val compact = remember { Prefs.compactMode(ctx) }
    var query by remember { mutableStateOf("") }
    var drawer by remember { mutableStateOf<Pair<UnitEntry, UnitStats>?>(null) }
    var itemSheet by remember { mutableStateOf<ItemStat?>(null) }
    var augmentSel by remember { mutableStateOf<AugmentSelection?>(null) }
    BackHandler(enabled = drawer != null || itemSheet != null || augmentSel != null) {
        when {
            augmentSel != null -> augmentSel = null
            itemSheet != null -> itemSheet = null
            else -> drawer = null
        }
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
                    Modifier.size(40.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        AppIcons.Back, "Back", Modifier.size(19.dp),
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
                val tabs = listOf("Champions", "Items", "Traits", "Augments", "Odds")
                tabs.forEachIndexed { i, label ->
                    val on = tab == i
                    Box(
                        Modifier.weight(1f)
                            .padding(end = if (i < tabs.lastIndex) 6.dp else 0.dp)
                            .clip(CircleShape)
                            .background(
                                if (on) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable { tab = i }
                            .padding(vertical = 10.dp),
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
                                2 -> "Search a trait…"
                                3 -> "Search an augment…"
                                else -> "Search an encounter…"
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
                0 -> ChampionsTab(stats, q, compact) { entry, unit -> drawer = entry to unit }
                1 -> ItemsTab(stats, q, compact) { itemSheet = it }
                2 -> TraitsTab(stats, q, compact)
                3 -> AugmentsTab(q, compact) { augmentSel = it }
                else -> OddsTab(q)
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
        val aug = augmentSel
        if (aug != null) {
            AugmentSheet(aug) { augmentSel = null }
        }
    }
}
