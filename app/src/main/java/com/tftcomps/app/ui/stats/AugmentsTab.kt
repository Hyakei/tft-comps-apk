package com.tftcomps.app.ui.stats

import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.CircularProgressIndicator
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A tapped augment plus the tier/rarity context it was tapped from. */
data class AugmentSelection(val info: AugmentInfo, val tier: String, val rarity: Int)

private fun rarityLabel(rarity: Int): String = when (rarity) {
    2 -> "Gold"
    3 -> "Prismatic"
    else -> "Silver"
}

private fun rarityColor(rarity: Int): Color = when (rarity) {
    2 -> Color(0xFFE3B341)
    3 -> Color(0xFFB388FF)
    else -> Color(0xFFB9C4CE)
}

/**
 * Augments tier list: rarity selector (Silver/Gold/Prismatic) and stage
 * selector (All/2-1/3-2/4-2) over augments.json, tier sections in a
 * 4-column icon grid. Searching ignores the stage filter (it searches
 * the rarity's full "All" list) but keeps the rarity selection.
 */
@Composable
fun AugmentsTab(query: String, compact: Boolean, onSelect: (AugmentSelection) -> Unit) {
    val ctx = LocalContext.current
    var data by remember { mutableStateOf<AugmentTierData?>(null) }
    var rarity by remember { mutableStateOf(1) }
    var stage by remember { mutableStateOf("All") }

    var loadFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val reload: suspend () -> Unit = {
        loadFailed = false
        val cached = withContext(Dispatchers.IO) { AugmentRepo.loadCached(ctx) }
        if (data == null) data = cached
        if (data == null) {
            val bundled = withContext(Dispatchers.IO) { AugmentRepo.loadBundled(ctx) }
            if (data == null) data = bundled
        }
        if (Prefs.autoSync(ctx)) {
            val r = withContext(Dispatchers.IO) { AugmentRepo.refresh(ctx) }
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
                        "Couldn't load augment data", fontSize = 13.sp,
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

    Column(Modifier.fillMaxSize()) {
        // Rarity selector
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (r in listOf(1, 2, 3)) {
                val on = rarity == r
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(
                            if (on) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable { rarity = r }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape)
                                .background(rarityColor(r))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            rarityLabel(r), fontSize = 13.sp,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            color = if (on) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        // Stage selector
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (s in listOf("All", "2-1", "3-2", "4-2")) {
                val on = stage == s
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(
                            if (on) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .clickable { stage = s }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        if (s == "All") "All stages" else s, fontSize = 12.5.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                        color = if (on) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val effectiveStage = if (query.isNotEmpty()) "All" else stage
        val list = d.lists.firstOrNull { it.rarity == rarity && it.stage == effectiveStage }
        val sections = listOf("S", "A", "B", "C").mapNotNull { tier ->
            val apis = (list?.tiers?.get(tier) ?: emptyList()).filter { api ->
                val info = d.augments[api]
                info != null && (query.isEmpty() || info.name.lowercase().contains(query))
            }
            if (apis.isEmpty()) null else tier to apis
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
            if (sections.isEmpty()) {
                item(key = "aug-empty") {
                    Text(
                        "No augments match",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
            sections.forEach { (tier, apis) ->
                item(key = "aug-h-$rarity-$effectiveStage-$tier") {
                    Row(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TierBadge(tier, if (compact) 24.dp else 28.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "$tier Tier", fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${apis.size} augment${if (apis.size == 1) "" else "s"}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(apis.chunked(4), key = { rowApis -> "aug-$rarity-$effectiveStage-$tier-${rowApis.first()}" }) { rowApis ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        rowApis.forEach { api ->
                            val info = d.augments[api]
                            if (info != null) {
                                AugmentTile(info, Modifier.weight(1f)) {
                                    onSelect(AugmentSelection(info, tier, rarity))
                                }
                            }
                        }
                        repeat(4 - rowApis.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Tier letter for an augment in the stage="All" list of its rarity. */
internal fun augmentTierOf(data: AugmentTierData, api: String, rarity: Int): String? {
    val list = data.lists.firstOrNull { it.rarity == rarity && it.stage == "All" } ?: return null
    return list.tiers.entries.firstOrNull { api in it.value }?.key
}

@Composable
fun AugmentTile(
    info: AugmentInfo,
    modifier: Modifier = Modifier,
    tier: String? = null,
    rarity: Int? = null,
    onClick: () -> Unit
) {
    Column(
        modifier.clickable { onClick() }.padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AssetImage(
            augmentPath(info.api),
            Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
        )
        Spacer(Modifier.height(5.dp))
        Text(
            info.name, fontSize = 11.sp, lineHeight = 13.sp,
            textAlign = TextAlign.Center, maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.height(28.dp)
        )
        if (tier != null && rarity != null) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TierBadge(tier, 20.dp)
                Spacer(Modifier.width(5.dp))
                // Rarity is conveyed by the dot (and the icon art's own
                // color); the word itself is redundant — and on narrow
                // guide tiles it wrapped mid-word ("Prism/atic").
                Box(
                    Modifier.size(7.dp).clip(CircleShape)
                        .background(rarityColor(rarity))
                )
            }
        }
    }
}

/** Augment detail: icon, tier + rarity, stage offered at, and description. */
@Composable
fun AugmentSheet(selection: AugmentSelection, overlay: Boolean = false, onClose: () -> Unit) {
    val info = selection.info
    StatsSheetScaffold(onClose = onClose, overlay = overlay) {
        // Min-height: short descriptions otherwise make a stubby sheet
        // hugging the screen bottom, which reads as "too low" — the
        // taller sheet lifts header + description up the screen.
        // heightIn must sit OUTSIDE verticalScroll to raise the viewport
        // itself (inside it only grows the scrollable content area).
        Column(
            Modifier.heightIn(min = 440.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssetImage(
                    augmentPath(info.api),
                    Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        info.name, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TierBadge(selection.tier, 24.dp)
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(8.dp).clip(CircleShape)
                                        .background(rarityColor(selection.rarity))
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    rarityLabel(selection.rarity),
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (info.stages.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    "Stage ${info.stages.joinToString(", ")}",
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                SheetCloseButton(onClose)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "DESCRIPTION", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                color = LocalAccentGold.current
            )
            if (info.description.isBlank()) {
                Text(
                    "No description available.",
                    fontSize = 14.sp, lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            } else {
                info.description.split("\n\n").filter { it.isNotBlank() }.forEach { para ->
                    Text(
                        para.trim(), fontSize = 14.sp, lineHeight = 21.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
