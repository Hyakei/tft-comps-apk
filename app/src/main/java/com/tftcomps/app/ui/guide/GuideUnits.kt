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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    expanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    augmentData: AugmentTierData? = null,
    stats: StatsData? = null,
    initialScroll: Int = 0,
    onScrollChanged: (String, Int) -> Unit = { _, _ -> },
    onOpenComp: (Triple<String, String, String>) -> Unit = {},
    onCopy: (String) -> Unit,
    onList: () -> Unit,
    onDock: () -> Unit,
    onStop: () -> Unit
) {
    val guide = data.guides[slug]
    // Stats sheets, same as the guide: unit / item / augment taps
    // open them inside this window (in-hierarchy scaffold, overlay
    // mode). Per-comp state, reset on slug change.
    var drawerUnit by remember(slug) { mutableStateOf<UnitEntry?>(null) }
    var itemSheet by remember(slug) { mutableStateOf<ItemStat?>(null) }
    var augmentSel by remember(slug) { mutableStateOf<AugmentSelection?>(null) }
    var itemNameNote by remember(slug) { mutableStateOf<String?>(null) }
    // Hoisted out of the expanded block: created inside it, the
    // state was disposed on every collapse and the panel reopened
    // scrolled to the top instead of where the user left it. The
    // service's saved value seeds it across dock/reopen too (the
    // whole ComposeView is recreated then), mirroring the panel
    // guide's scroll; a different comp starts at the top because
    // the caller passes 0 for a slug mismatch.
    val miniScrollState = remember(slug) {
        androidx.compose.foundation.ScrollState(initialScroll)
    }
    LaunchedEffect(miniScrollState, slug) {
        snapshotFlow { miniScrollState.value }
            .collect { v -> onScrollChanged(slug, v) }
    }
    val openUnit: (UnitEntry) -> Unit = { u ->
        if (stats?.units?.containsKey(u.icon) == true) {
            if (!expanded) onToggleExpand()
            drawerUnit = u
        }
    }
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: tier badge + comp name only. The style pill is
            // gone from the mini bar — sharing this narrow row, it
            // starved the name down to a ".." stub (two weighted
            // children split what the pill left) and on long tags
            // like 1-COST REROLL crushed the close button into a
            // sliver. The name now owns all leftover space.
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TierBadge(tier, 22.dp)
                Spacer(Modifier.width(7.dp))
                Text(
                    name, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.weight(1f).clickable { onToggleExpand() }
                )
            }
            // Breathing room so an ellipsized name never touches
            // the first button's circle.
            Spacer(Modifier.width(6.dp))
            // Right: the action buttons sit outside the weighted
            // container, so they are measured first and can never
            // shrink or clip, whatever the comp name's length.
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MiniButton(onClick = onToggleFavorite) {
                    Icon(
                        Icons.Filled.Star,
                        if (favorite) "Remove from favorites" else "Add to favorites",
                        Modifier.size(15.dp),
                        tint = if (favorite) LocalAccentGold.current
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
                }
                MiniButton(onClick = onToggleExpand) {
                    Icon(
                        if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                        if (expanded) "Collapse panel" else "Expand panel",
                        Modifier.size(17.dp)
                    )
                }
                val tc = guide?.teamcode
                if (tc != null) {
                    MiniButton(onClick = { onCopy(tc) }) {
                        Icon(AppIcons.Copy, "Copy team code", Modifier.size(15.dp))
                    }
                }
                MiniButton(onClick = onList) {
                    Icon(Icons.Filled.List, "Comp list", Modifier.size(15.dp))
                }
                MiniButton(onClick = onDock) {
                    Icon(AppIcons.Minus, "Dock panel", Modifier.size(15.dp))
                }
                MiniButton(onClick = onStop) {
                    Icon(Icons.Filled.Close, "Close panel", Modifier.size(15.dp))
                }
            }
        }
        if (guide != null && guide.board.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                guide.board.forEach { e ->
                    Box(
                        Modifier.weight(1f).clickable { openUnit(e) },
                        contentAlignment = Alignment.TopCenter
                    ) {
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
        if (expanded && guide != null) {
            // Guide panel merged into the MiniBar window (user
            // decision 2026-12-13): every guide section, scrolling
            // inside the fixed expanded window height.
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            )
            Column(
                Modifier.fillMaxWidth().weight(1f)
                    .verticalScroll(miniScrollState)
                    .padding(top = 8.dp)
            ) {
                if (guide.teamcode != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Team Code", fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = LocalAccentGold.current,
                            modifier = Modifier.weight(1f)
                        )
                        PillButton(onClick = { onCopy(guide.teamcode) }) {
                            Icon(AppIcons.Copy, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                if (guide.reqaug != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AssetImage(
                            augmentPath(guide.reqaug.first),
                            Modifier.size(24.dp).clip(RoundedCornerShape(6.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Required Augment: ", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(guide.reqaug.second, fontSize = 13.sp)
                    }
                }
                if (guide.unlock.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(11.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lock, null, Modifier.size(13.dp), tint = Gold)
                            Spacer(Modifier.width(6.dp))
                            Text("Needs unlock", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        guide.unlock.forEach { u ->
                            Row(
                                Modifier.padding(top = 7.dp).clickable {
                                    openUnit(UnitEntry(u.name, u.icon, emptyList(), u.cost))
                                },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HexUnit(unitPath(u.icon), u.cost, 22.dp)
                                Spacer(Modifier.width(9.dp))
                                Column {
                                    Text(u.name, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        u.cond, fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }
                val fam = data.familyOf(name, tier, slug)
                if (fam != null && fam.size > 1) {
                    SectionTitle("Sub Comps")
                    fam.filter { it.third != slug }.forEach { (n, t, s2) ->
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onOpenComp(Triple(n, t, s2)) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TierBadge(t, 22.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                n, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "›", fontSize = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                // Full guide sections (user decision 2026-12-13:
                // "masukan semua") in the guide's own order, with
                // the guide's tappable stats sheets.
                if (guide.board.isNotEmpty()) {
                    SectionTitle("Final Board")
                    FlowTiles(guide.board, 52.dp, onUnit = openUnit)
                }
                val augData = augmentData
                if (augData != null && guide.augs.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Augments", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            guide.augs.forEach { api ->
                                val info = augData.augments[api]
                                if (info != null) {
                                    AssetImage(
                                        augmentPath(api),
                                        Modifier.size(36.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .clickable {
                                                val tier = augmentTierOf(
                                                    augData, api, info.rarity
                                                )
                                                augmentSel = AugmentSelection(
                                                    info, tier ?: "?", info.rarity
                                                )
                                            }
                                    )
                                }
                            }
                        }
                        if (guide.augTypes.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                guide.augTypes.forEachIndexed { i, t ->
                                    if (i > 0) {
                                        Text(
                                            "›", fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 5.dp)
                                        )
                                    }
                                    Box(
                                        Modifier.clip(RoundedCornerShape(50))
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            when (t.uppercase()) {
                                                "ECON" -> "Econ"
                                                "ITEMS" -> "Items"
                                                "COMBAT" -> "Combat"
                                                "HERO" -> "Hero"
                                                "EMBLEM" -> "Emblem"
                                                else -> t.lowercase()
                                                    .replaceFirstChar { it.uppercase() }
                                            },
                                            fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (guide.lvlup.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        guide.lvlup.forEachIndexed { i, e ->
                            if (i > 0) {
                                Box(
                                    Modifier.padding(top = 14.dp, start = 2.dp, end = 2.dp)
                                        .size(18.dp).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("+", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Box(Modifier.clickable { openUnit(e) }) {
                                UnitTile(e, 48.dp)
                                Box(
                                    Modifier.align(Alignment.TopEnd)
                                        .offset(x = 4.dp, y = (-4).dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        "Lv ${e.level}", fontSize = 8.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
                if (guide.traits.isNotEmpty()) {
                    SectionTitle("Traits")
                    TraitChips(guide.traits)
                }
                if (guide.early.isNotEmpty()) {
                    SectionTitle("Early Units")
                    FlowTiles(guide.early, 52.dp, onUnit = openUnit)
                }
                if (guide.iprio.isNotEmpty()) {
                    SectionTitle("Item Priority")
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        horizontalArrangement =
                            Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        guide.iprio.forEachIndexed { i, api ->
                            if (i > 0) {
                                Text(
                                    "›", fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 9.dp)
                                )
                            }
                            val found = stats?.items?.firstOrNull { it.api == api }
                            AssetImage(
                                itemPath(api),
                                Modifier.size(36.dp).clip(RoundedCornerShape(9.dp))
                                    .clickable {
                                        if (found != null) {
                                            itemSheet = found
                                            itemNameNote = null
                                        } else {
                                            itemNameNote = api
                                                .removePrefix("DA_")
                                                .replace(Regex("\\d+$"), "")
                                        }
                                    }
                            )
                        }
                    }
                    val note = itemNameNote
                    if (note != null) {
                        Text(
                            note, fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
                if (guide.pos.isNotEmpty()) {
                    SectionTitle("Positioning")
                    PositioningBoard(guide, onUnit = openUnit)
                }
                if (guide.flex.isNotEmpty()) {
                    SectionTitle("Flex Units")
                    FlowTiles(guide.flex, 52.dp, onUnit = openUnit)
                }
                if (guide.alt.isNotEmpty()) {
                    SectionTitle("Alt Builds")
                    FlowTiles(guide.alt, 52.dp, onUnit = openUnit)
                }
                BodySections(guide.body)
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    val du = drawerUnit
    val duStats = if (du != null) stats?.units?.get(du.icon) else null
    if (du != null && duStats != null && stats != null) {
        UnitStatsSheet(du, duStats, stats.patch, overlay = true) { drawerUnit = null }
    }
    val ish = itemSheet
    if (ish != null && stats != null) {
        ItemStatsSheet(
            ish, stats, overlay = true, onClose = { itemSheet = null }
        ) { entry, _ ->
            itemSheet = null
            drawerUnit = entry
        }
    }
    val augSel = augmentSel
    if (augSel != null) {
        AugmentSheet(augSel, overlay = true) { augmentSel = null }
    }
    }
}

@Composable
internal fun MiniButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    // Fixed 28dp circle with no weighted or shared measurement:
    // it renders at exactly this size in every bar, so a long comp
    // name can never squeeze it (the old 38dp hit boxes plus the
    // style pill overflowed the row and clipped the last button).
    Box(
        Modifier.size(28.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { content() }
}
