package com.tftcomps.app.ui.stats

import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Little Buddy Bot reference tables (lbb.json): shop odds by level,
 * augment tier odds, player damage by stage, and opening encounter
 * odds. Loads cache → bundled → refresh like the Augments tab;
 * a non-empty search query filters the encounter list only.
 */
@Composable
fun OddsTab(query: String) {
    val ctx = LocalContext.current
    var data by remember { mutableStateOf<LbbData?>(null) }

    var loadFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reload: suspend () -> Unit = {
        loadFailed = false
        val cached = withContext(Dispatchers.IO) { LbbRepo.loadCached(ctx) }
        if (data == null) data = cached
        if (data == null) {
            val bundled = withContext(Dispatchers.IO) { LbbRepo.loadBundled(ctx) }
            if (data == null) data = bundled
        }
        if (Prefs.autoSync(ctx)) {
            val r = withContext(Dispatchers.IO) { LbbRepo.refresh(ctx) }
            if (r is RefreshResult.Updated) data = r.data
        }
        if (data == null) loadFailed = true
    }
    LaunchedEffect(Unit) { reload() }

    val d = data
    if (d == null) {
        if (loadFailed) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Couldn't load reference data", fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Check your connection, then try again.", fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { scope.launch { reload() } }) {
                        Text("Try again", fontSize = 12.sp)
                    }
                }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }
        return
    }

    val searching = query.isNotBlank()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (!searching) {
            OddsSectionTitle("Shop Odds")
            OddsCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OddsHeaderCell("Level", Modifier.weight(1.15f), TextAlign.Start)
                    d.bags.forEach { bag ->
                        OddsHeaderCell(bag.cost, Modifier.weight(1f))
                    }
                    OddsHeaderCell("XP", Modifier.weight(0.85f))
                }
                OddsDivider()
                d.shopLevels.forEach { lv ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Lv ${lv.level}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1.15f)
                        )
                        lv.odds.forEach { odd ->
                            Text(
                                odd?.let { "$it%" } ?: "—", fontSize = 13.sp,
                                color = if (odd == null) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            lv.xp?.let { "+$it" } ?: "—", fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(0.85f)
                        )
                    }
                }
                OddsDivider()
                d.bags.forEachIndexed { i, bag ->
                    if (i > 0) Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(
                            bag.cost, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.width(74.dp)
                        )
                        Text(
                            "${bag.copies} copies", fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.width(86.dp)
                        )
                        Text(
                            bag.units, fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OddsSectionTitle("Augment Odds")
            Text(
                "Tier chance at each slot, and the full combination's odds.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            OddsCard {
                Row(Modifier.fillMaxWidth()) {
                    OddsHeaderCell("Augment 1", Modifier.weight(1f))
                    OddsHeaderCell("Augment 2", Modifier.weight(1f))
                    OddsHeaderCell("Augment 3", Modifier.weight(1f))
                    OddsHeaderCell("Odds", Modifier.width(44.dp))
                }
                OddsDivider()
                d.augmentOdds.forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        row.tiers.forEachIndexed { i, tier ->
                            Column(
                                Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    tier, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    color = augmentTierColor(tier), textAlign = TextAlign.Center
                                )
                                Text(
                                    "${row.slotOdds.getOrNull(i) ?: 0}%", fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        Text(
                            "${row.odds}%", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = LocalAccentGold.current, textAlign = TextAlign.Center,
                            modifier = Modifier.width(44.dp)
                        )
                    }
                }
            }

            OddsSectionTitle("Player Damage")
            Text(
                "Damage taken = base damage + 1 per surviving enemy unit.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            OddsCard {
                d.damageBase.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        pair.forEach { e ->
                            Row(Modifier.weight(1f)) {
                                Text(
                                    "Stage ${e.stage}", fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${e.damage}", fontSize = 13.sp,
                                    fontWeight = if (e.stage == 8) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (e.stage == 8) LocalAccentGold.current
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.width(44.dp)
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        val encounters = if (searching) {
            d.encounters.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.champion.contains(query, ignoreCase = true)
            }
        } else {
            d.encounters
        }
        OddsSectionTitle("Encounter Odds")
        if (encounters.isEmpty()) {
            Text(
                "No encounters match your search.",
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        } else {
            OddsCard {
                encounters.forEachIndexed { i, e ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${e.pct}%", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = LocalAccentGold.current,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(42.dp)
                        )
                        Text(
                            e.name, fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            e.champion, fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (i < encounters.lastIndex) OddsDivider()
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "Source: ${d.source} · Patch ${d.patch}",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(18.dp))
    }
}

internal fun augmentTierColor(tier: String): Color = when (tier) {
    "Gold" -> Color(0xFFE3B341)
    "Prismatic" -> Color(0xFFB388FF)
    else -> Color(0xFFB9C4CE)
}

@Composable
internal fun OddsSectionTitle(text: String) {
    Text(
        text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        color = LocalAccentGold.current,
        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
    )
}

@Composable
internal fun OddsCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) { content() }
}

@Composable
internal fun OddsHeaderCell(text: String, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Center) {
    Text(
        text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = align, modifier = modifier
    )
}

@Composable
internal fun OddsDivider() {
    Box(
        Modifier.fillMaxWidth().height(1.dp)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f))
    )
}
