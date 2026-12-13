package com.tftcomps.app.ui.guide

import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*
import com.tftcomps.app.ui.stats.AugmentSelection
import com.tftcomps.app.ui.stats.AugmentSheet
import com.tftcomps.app.ui.stats.ItemStatsSheet
import com.tftcomps.app.ui.stats.UnitStatsSheet
import com.tftcomps.app.ui.stats.augmentTierOf

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner

// ---------- Guide screen (main app + expanded overlay share this) ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuideScreen(
    data: CompData,
    name: String,
    tier: String,
    slug: String,
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onOpenComp: (String, String, String) -> Unit,
    onCopy: (String) -> Unit,
    stats: StatsData? = null,
    augmentData: AugmentTierData? = null,
    onBack: (() -> Unit)? = null,
    onDock: (() -> Unit)? = null,
    onStop: (() -> Unit)? = null,
    /** Hoisted by the overlay so the scroll survives branch switches
     *  and minimize/restore; the main app uses the default, keyed by
     *  slug so switching comps (e.g. via Sub Comps) starts at the top
     *  instead of inheriting the previous comp's scroll offset. */
    scrollState: ScrollState = remember(slug) { ScrollState(0) }
) {
    val guide = data.guides[slug]
    // Sheet/note state is per-comp: reset when the slug changes so a
    // sub-comp never inherits the parent comp's open drawer or note.
    var drawerUnit by remember(slug) { mutableStateOf<UnitEntry?>(null) }
    var itemSheet by remember(slug) { mutableStateOf<ItemStat?>(null) }
    var augmentSel by remember(slug) { mutableStateOf<AugmentSelection?>(null) }
    var itemNameNote by remember(slug) { mutableStateOf<String?>(null) }
    val openUnit: (UnitEntry) -> Unit = { u ->
        if (stats?.units?.containsKey(u.icon) == true) drawerUnit = u
    }
    // Back closes an open sheet/drawer first instead of leaving the
    // guide. Only where a back dispatcher exists (the main activity) —
    // the overlay window provides none, so it is skipped there.
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(enabled = itemSheet != null || drawerUnit != null || augmentSel != null) {
            when {
                augmentSel != null -> augmentSel = null
                itemSheet != null -> itemSheet = null
                else -> drawerUnit = null
            }
        }
    }
    // Overlay controls (< / — / ✕) live in a fixed top bar above the
    // scrollable content — never overlaid on it — so scrolling can no
    // longer slide Team Code / Copy or section headers underneath
    // them. The main app passes none of these and gets no bar.
    val overlayControls = onBack != null || onDock != null || onStop != null
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        if (overlayControls) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) {
                    // 48dp hit area (minimum touch target), 32dp visual
                    // circle aligned to the start edge so it sits flush.
                    Box(
                        Modifier.size(48.dp).clickable { onBack() },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(AppIcons.Back, "Back", Modifier.size(18.dp))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (onDock != null) {
                    Box(
                        Modifier.size(48.dp).clickable { onDock() },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(AppIcons.Minus, "Dock panel", Modifier.size(16.dp))
                        }
                    }
                }
                if (onDock != null && onStop != null) {
                    Spacer(Modifier.width(4.dp))
                }
                if (onStop != null) {
                    Box(
                        Modifier.size(48.dp).clickable { onStop() },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            Modifier.size(32.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, "Close panel", Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(scrollState).padding(18.dp)
        ) {
        if (guide == null) {
            Text("Guide not available offline.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        // Title row
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (guide.hard || guide.play != null) {
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (guide.hard) {
                            Box(
                                Modifier.clip(RoundedCornerShape(6.dp))
                                    .background(TIER_COLORS["S"] ?: Color.Red)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text("HARD", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111111))
                            }
                            if (guide.play != null) {
                                Spacer(Modifier.width(6.dp))
                            }
                        }
                        if (guide.play != null) {
                            PlayChip(guide.play)
                        }
                    }
                }
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape)
                    .clickable { onToggleFavorite() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Star,
                    contentDescription = if (favorite) "Remove from favorites" else "Add to favorites",
                    tint = if (favorite) LocalAccentGold.current
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            val file = guide.thumb.removePrefix("units/")
            val carryCost = (guide.board + guide.pos.flatten()).firstOrNull { it?.icon == file }?.cost ?: 5
            HexUnit(guide.thumb, carryCost, 44.dp)
        }

        // Team code
        if (guide.teamcode != null) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Team Code", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LocalAccentGold.current, modifier = Modifier.weight(1f))
                PillButton(onClick = { onCopy(guide.teamcode) }) {
                    Icon(AppIcons.Copy, null, Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copy", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Required augment
        if (guide.reqaug != null) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssetImage(augmentPath(guide.reqaug.first), Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)))
                Spacer(Modifier.width(8.dp))
                Text("Required Augment: ", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(guide.reqaug.second, fontSize = 14.sp)
            }
        }

        // Unlock box
        if (guide.unlock.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, Modifier.size(14.dp), tint = Gold)
                    Spacer(Modifier.width(6.dp))
                    Text("Needs unlock", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
                guide.unlock.forEach { u ->
                    // Tappable when the unit has stats: opens its
                    // drawer, like every other unit tile in the guide.
                    val hasStats = stats?.units?.containsKey(u.icon) == true
                    Row(
                        Modifier.padding(top = 7.dp)
                            .then(
                                if (hasStats) Modifier.clickable {
                                    openUnit(UnitEntry(u.name, u.icon, emptyList(), u.cost))
                                } else Modifier
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HexUnit(unitPath(u.icon), u.cost, 22.dp)
                        Spacer(Modifier.width(9.dp))
                        Column {
                            Text(u.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(u.cond, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 15.sp)
                        }
                    }
                }
            }
        }

        // Sub comps
        val fam = data.familyOf(name, tier, slug)
        if (fam != null && fam.size > 1) {
            SectionTitle("Sub Comps")
            fam.filter { it.third != slug }.forEach { (n, t, s) ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onOpenComp(n, t, s) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TierBadge(t, 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(n, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("›", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Final board
        if (guide.board.isNotEmpty()) {
            SectionTitle("Final Board")
            FlowTiles(guide.board, 58.dp, onUnit = openUnit)
        }

        // Recommended augments for this comp: a simple card with a row of
        // tappable icons (like Academy's guide page), opening the shared
        // augment detail sheet. Augment types (Econ/Items/Combat...) are
        // shown as pills under the row when the guide declares them.
        val augData = augmentData
        if (augData != null && guide.augs.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Augments", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    guide.augs.forEach { api ->
                        val info = augData.augments[api]
                        if (info != null) {
                            Box(
                                Modifier.size(48.dp)
                                    .semantics { contentDescription = info.name }
                                    .clickable {
                                        val tier = augmentTierOf(augData, api, info.rarity)
                                        augmentSel = AugmentSelection(info, tier ?: "?", info.rarity)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                AssetImage(
                                    augmentPath(api),
                                    Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                                )
                            }
                        }
                    }
                }
                if (guide.augTypes.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        guide.augTypes.forEachIndexed { i, t ->
                            if (i > 0) {
                                Text(
                                    "›", fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                            }
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    when (t.uppercase()) {
                                        "ECON" -> "Econ"
                                        "ITEMS" -> "Items"
                                        "COMBAT" -> "Combat"
                                        "HERO" -> "Hero"
                                        "EMBLEM" -> "Emblem"
                                        else -> t.lowercase().replaceFirstChar { it.uppercase() }
                                    },
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Level-up units
        if (guide.lvlup.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                guide.lvlup.forEachIndexed { i, e ->
                    if (i > 0) {
                        Box(
                            Modifier.padding(top = 16.dp, start = 2.dp, end = 2.dp)
                                .size(20.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "+", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Box {
                        UnitTile(e, 52.dp)
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                "Lv ${e.level}", fontSize = 9.sp, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Traits
        if (guide.traits.isNotEmpty()) {
            SectionTitle("Traits")
            TraitChips(guide.traits)
        }

        // Early units
        if (guide.early.isNotEmpty()) {
            SectionTitle("Early Units")
            FlowTiles(guide.early, 58.dp, onUnit = openUnit)
        }

        // Item priority — icons are tappable: with stats loaded, a tap
        // opens the item's stats sheet; otherwise the item's name is
        // shown under the row so unfamiliar items can be identified.
        if (guide.iprio.isNotEmpty()) {
            SectionTitle("Item Priority")
            FlowRow(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                guide.iprio.forEachIndexed { i, api ->
                    if (i > 0) {
                        Text(
                            "›", fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                    val found = stats?.items?.firstOrNull { it.api == api }
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (found != null) {
                                    itemSheet = found
                                    itemNameNote = null
                                } else {
                                    itemNameNote = prettifyItemApi(api)
                                }
                            }
                            .semantics {
                                contentDescription = found?.name ?: prettifyItemApi(api)
                            }
                    ) {
                        AssetImage(itemPath(api), Modifier.fillMaxSize())
                    }
                }
            }
            val note = itemNameNote
            if (note != null) {
                Text(
                    note, fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }

        // Positioning board
        if (guide.pos.isNotEmpty()) {
            SectionTitle("Positioning")
            PositioningBoard(guide, onUnit = openUnit)
        }

        // Flex units
        if (guide.flex.isNotEmpty()) {
            SectionTitle("Flex Units")
            FlowTiles(guide.flex, 58.dp, onUnit = openUnit)
        }

        // Alt builds
        if (guide.alt.isNotEmpty()) {
            SectionTitle("Alt Builds")
            FlowTiles(guide.alt, 58.dp)
        }

        // Guide body (stage tips from the site, stored as simple h4/p HTML)
        BodySections(guide.body)

        Spacer(Modifier.height(28.dp))
        }
    }
    val du = drawerUnit
    val duStats = if (du != null) stats?.units?.get(du.icon) else null
    if (du != null && duStats != null && stats != null) {
        UnitStatsSheet(du, duStats, stats.patch, overlay = onBack != null) { drawerUnit = null }
    }
    val ish = itemSheet
    if (ish != null && stats != null) {
        ItemStatsSheet(
            ish, stats, onClose = { itemSheet = null },
            overlay = onBack != null
        ) { entry, _ ->
            itemSheet = null
            drawerUnit = entry
        }
    }
    val augSel = augmentSel
    if (augSel != null) {
        AugmentSheet(augSel, overlay = onBack != null) { augmentSel = null }
    }
    }
}

/** Fallback display name for an item api name (used when stats data
 *  has no entry for it): strips the set prefix/suffix and splits
 *  camelCase, e.g. DA_BFSword19 -> "BF Sword". */
private fun prettifyItemApi(api: String): String {
    var s = api.removePrefix("DA_")
    if (s.length > 2 && s[s.length - 2].isDigit() && s.last().isDigit()) {
        s = s.dropLast(2)
    }
    val spaced = s.replace("_", " ")
        .replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
    return spaced.replaceFirstChar { it.uppercase() }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = LocalAccentGold.current,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
    )
}

@Composable
internal fun PillButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier.clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}
