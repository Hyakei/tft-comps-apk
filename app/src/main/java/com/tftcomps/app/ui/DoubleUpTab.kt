package com.tftcomps.app.ui

import com.tftcomps.app.data.*
import com.tftcomps.app.ui.guide.FlowTiles
import com.tftcomps.app.ui.guide.PillButton
import com.tftcomps.app.ui.guide.SectionTitle
import com.tftcomps.app.ui.guide.TraitChips
import com.tftcomps.app.ui.stats.ItemStatsSheet
import com.tftcomps.app.ui.stats.UnitStatsSheet

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private fun fmtAvg(avg: Double): String = String.format(Locale.US, "%.2f", avg)

private fun fmtGames(games: Int): String =
    if (games >= 1000) "${games / 1000}k games" else "$games games"


/** Top carry unit (most build games), for the row/detail hex. */
private fun DuComp.topCarry(): DuUnit? {
    val board = finalBoard
    val top = builds.maxByOrNull { it.games }
    return board?.units?.firstOrNull { it.name == top?.name }
        ?: board?.units?.maxByOrNull { it.cost }
}

/**
 * Double Up menu: MetaTFT clustered comps, not Academy guides, so
 * rows use the exact Comps row anatomy with an AVG chip instead of
 * play style, and the header names the source.
 */
@Composable
fun DoubleUpScreen(data: DoubleUpData, stats: StatsData? = null, onCopy: (String) -> Unit) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = data.comps.firstOrNull { it.id == selectedId }
    if (selected != null) {
        BackHandler { selectedId = null }
        DoubleUpDetail(selected, onCopy, stats = stats)
        return
    }
    LazyColumn(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 14.dp)
    ) {
        item {
            Column(Modifier.padding(top = 16.dp, bottom = 4.dp)) {
                Text(
                    "Double Up",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    "Patch ${data.patch} · MetaTFT · avg placement",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        doubleUpTierItems(data.comps, overlay = false) { comp ->
            selectedId = comp.id
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

/**
 * Tier sections + rows shared by the main-app tab and the overlay
 * panel, mirroring the Comps list: a tier header per non-empty
 * tier, then comp rows in avg order (the sync pre-sorts).
 */
internal fun LazyListScope.doubleUpTierItems(
    comps: List<DuComp>,
    overlay: Boolean,
    onOpen: (DuComp) -> Unit
) {
    val tiers = listOf("S", "A", "B", "C") +
        comps.map { it.tier }.distinct().filter { it !in listOf("S", "A", "B", "C") }
    for (tier in tiers) {
        val shown = comps.filter { it.tier == tier }
        if (shown.isEmpty()) continue
        item(key = "du-h-$tier", contentType = "du-tier-header") {
            Row(
                Modifier.fillMaxWidth()
                    .padding(top = if (overlay) 10.dp else 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TierBadge(tier, if (overlay) 24.dp else 30.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    "$tier Tier",
                    fontSize = if (overlay) 13.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${shown.size} comp${if (shown.size == 1) "" else "s"}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        itemsIndexed(
            shown,
            key = { _, it -> "du-${it.id}" },
            contentType = { _, _ -> "du-comp" }
        ) { index, comp ->
            DoubleUpRow(comp, overlay, showDivider = index < shown.lastIndex) {
                onOpen(comp)
            }
        }
    }
}

/**
 * Row with exactly the Comps row anatomy for its surface: main app
 * is a flat row (large carry hex, name + chip, subtitle, trait
 * chips, board strip, hairline divider); overlay is the tier-
 * outlined card without carry hex or trait chips. AVG takes the
 * play-style chip slot; Double Up has no unlock/favorite, so those
 * slots stay empty and games move to the subtitle.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DoubleUpRow(
    comp: DuComp,
    overlay: Boolean = false,
    showDivider: Boolean = false,
    onClick: () -> Unit
) {
    val tierColor = TIER_COLORS[comp.tier] ?: Color.Gray
    val board = comp.finalBoard
    val carry = remember(comp) {
        comp.topCarry()?.let { it.icon to it.cost }
    }
    Column {
        Column(
            Modifier.fillMaxWidth()
                .then(
                    if (overlay) {
                        Modifier.clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(
                                1.dp, tierColor.copy(alpha = 0.55f),
                                RoundedCornerShape(16.dp)
                            )
                    } else {
                        // Minimalist main list: no card fill, no tier border.
                        Modifier
                    }
                )
                .clickable { onClick() }
                .padding(
                    horizontal = if (overlay) 12.dp else 2.dp,
                    vertical = if (overlay) 10.dp else 12.dp
                )
        ) {
            Row(verticalAlignment = Alignment.Top) {
                if (!overlay && carry != null) {
                    HexUnit(unitPath(carry.first), carry.second, 46.dp)
                    Spacer(Modifier.width(11.dp))
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            comp.name,
                            fontSize = if (overlay) 13.5.sp else 16.5.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(6.dp))
                        PlayChip("AVG ${fmtAvg(comp.avg)}")
                    }
                    Text(
                        "${fmtGames(comp.games)} · MetaTFT",
                        fontSize = if (overlay) 11.sp else 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    if (!overlay && board != null) {
                        val chips = remember(board.traits) {
                            board.traits.filter { it.third >= 2 }
                                .sortedByDescending { it.third }
                        }
                        if (chips.isNotEmpty()) {
                            FlowRow(
                                Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                chips.forEach { (api, name, count) ->
                                    TraitChip(api, name, count)
                                }
                            }
                        }
                    }
                }
            }
            if (board != null && board.units.isNotEmpty()) {
                val itemsByUnit = remember(comp) {
                    comp.builds.associate { it.name to it.items }
                }
                CompBoardStrip(board.units.map { unit ->
                    UnitEntry(
                        unit.name, unit.icon,
                        itemsByUnit[unit.name].orEmpty(), unit.cost
                    )
                })
            }
        }
        if (overlay) {
            Spacer(Modifier.height(8.dp))
        } else if (showDivider) {
            // Minimalist main list: flat rows split by a hairline.
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            )
        }
    }
}

@Composable
internal fun DoubleUpDetail(
    comp: DuComp,
    onCopy: (String) -> Unit,
    stats: StatsData? = null,
    overlay: Boolean = false,
    // Hoisted by the overlay panel so detail scroll survives
    // dock/reopen like the guide's; main app uses the default.
    scrollState: ScrollState = remember(comp.id) { ScrollState(0) }
) {
    var drawerUnit by remember(comp.id) { mutableStateOf<UnitEntry?>(null) }
    var itemSheet by remember(comp.id) { mutableStateOf<ItemStat?>(null) }
    val openUnit: (UnitEntry) -> Unit = { u ->
        if (stats?.units?.containsKey(u.icon) == true) drawerUnit = u
    }
    val openItem: (String) -> Unit = { api ->
        stats?.items?.firstOrNull { it.api == api }?.let { itemSheet = it }
    }
    // Back closes an open sheet first (main app only; the overlay
    // window has no back dispatcher), like the guide.
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(enabled = itemSheet != null || drawerUnit != null) {
            if (itemSheet != null) itemSheet = null else drawerUnit = null
        }
    }
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(scrollState)
            .padding(18.dp)
    ) {
        // Title row, exactly the guide's: name + chip left, carry
        // hex right. No star (Double Up has no favorites) and no
        // tier badge (the guide header has none either).
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(comp.name, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                PlayChip("AVG ${fmtAvg(comp.avg)}")
                Spacer(Modifier.height(5.dp))
                Text(
                    "${fmtGames(comp.games)} · MetaTFT",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            comp.topCarry()?.let { carry ->
                Spacer(Modifier.width(8.dp))
                HexUnit(unitPath(carry.icon), carry.cost, 44.dp)
            }
        }

        DoubleUpSections(comp, onCopy, onUnit = openUnit, onItem = openItem)
        Spacer(Modifier.height(28.dp))
    }
    DoubleUpSheets(
        stats, overlay, drawerUnit, itemSheet,
        onCloseUnit = { drawerUnit = null },
        onCloseItem = { itemSheet = null },
        onOpenUnit = { entry -> itemSheet = null; drawerUnit = entry }
    )
    }
}

/** Unit/item stats sheets over a Double Up detail, identical to
 *  the guide's: lookup by icon filename, nothing shown when stats
 *  are unavailable or the unit is unknown. */
@Composable
private fun DoubleUpSheets(
    stats: StatsData?,
    overlay: Boolean,
    drawerUnit: UnitEntry?,
    itemSheet: ItemStat?,
    onCloseUnit: () -> Unit,
    onCloseItem: () -> Unit,
    onOpenUnit: (UnitEntry) -> Unit
) {
    val duStats = if (drawerUnit != null) stats?.units?.get(drawerUnit.icon) else null
    if (drawerUnit != null && duStats != null && stats != null) {
        UnitStatsSheet(drawerUnit, duStats, stats.patch, overlay = overlay) {
            onCloseUnit()
        }
    }
    if (itemSheet != null && stats != null) {
        ItemStatsSheet(
            itemSheet, stats, onClose = onCloseItem, overlay = overlay
        ) { entry, _ -> onOpenUnit(entry) }
    }
}

/**
 * Detail body shared by the main-app detail, the overlay panel
 * detail and the expanded Double Up MiniBar, in the guide
 * detail's order and components: Team Code, Final Board (the
 * level-8 board), the other level boards, Traits, Carry Items.
 * No Augments card — MetaTFT clusters carry no augment data.
 * [compact] mirrors the guide MiniBar's smaller scale.
 */
@Composable
internal fun DoubleUpSections(
    comp: DuComp,
    onCopy: (String) -> Unit,
    compact: Boolean = false,
    onUnit: ((UnitEntry) -> Unit)? = null,
    onItem: ((String) -> Unit)? = null
) {
    val itemsByUnit = remember(comp) {
        comp.builds.associate { it.name to it.items }
    }
    fun entries(board: DuBoard): List<UnitEntry> =
        board.units.map { unit ->
            UnitEntry(
                unit.name, unit.icon,
                itemsByUnit[unit.name].orEmpty(), unit.cost
            )
        }

    // Team code, guide style: gold header + Copy pill right.
    comp.teamcode?.let { code ->
        Spacer(Modifier.height(if (compact) 0.dp else 14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Team Code", fontSize = if (compact) 14.sp else 15.sp,
                fontWeight = FontWeight.Bold, color = LocalAccentGold.current,
                modifier = Modifier.weight(1f)
            )
            PillButton(onClick = { onCopy(code) }) {
                Icon(AppIcons.Copy, null, Modifier.size(if (compact) 14.dp else 15.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Copy", fontSize = if (compact) 12.5.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    val tileSize = if (compact) 52.dp else 58.dp
    val final = comp.finalBoard
    if (final != null && final.units.isNotEmpty()) {
        SectionTitle("Final Board")
        Text(
            "Level ${final.level} · Avg ${fmtAvg(final.avg)} · ${fmtGames(final.games)}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        FlowTiles(entries(final), tileSize, onUnit = onUnit)
    }
    comp.boards.filter { it.level != final?.level }
        .sortedBy { it.level }
        .forEach { board ->
            if (board.units.isEmpty()) return@forEach
            SectionTitle("Level ${board.level} Board")
            Text(
                "Avg ${fmtAvg(board.avg)} · ${fmtGames(board.games)}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            FlowTiles(entries(board), tileSize, onUnit = onUnit)
        }

    // Traits of the final board, guide chips. Breakpoint level
    // isn't in doubleup.json, so chips use the plain (level 0)
    // border instead of faking an active highlight.
    val traits = final?.traits.orEmpty()
    if (traits.isNotEmpty()) {
        SectionTitle("Traits")
        TraitChips(traits.map { (api, name, count) ->
            TraitEntry(api, name, count, 0)
        })
    }

    if (comp.builds.isNotEmpty()) {
        SectionTitle("Carry Items")
        comp.builds.forEach { build ->
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssetImage(
                    unitPath(build.icon),
                    Modifier.size(40.dp).clip(CircleShape)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline,
                            CircleShape
                        )
                        .then(
                            if (onUnit != null) Modifier.clickable {
                                onUnit(
                                    UnitEntry(
                                        build.name, build.icon, build.items,
                                        comp.finalBoard?.units
                                            ?.firstOrNull { it.name == build.name }
                                            ?.cost ?: 0
                                    )
                                )
                            } else Modifier
                        )
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        build.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "Avg ${fmtAvg(build.avg)} · ${fmtGames(build.games)}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    build.items.forEach { api ->
                        AssetImage(
                            itemPath(api),
                            Modifier.size(34.dp).clip(CircleShape)
                                .then(
                                    if (onItem != null)
                                        Modifier.clickable { onItem(api) }
                                    else Modifier
                                )
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/**
 * Double Up MiniBar: mirrors the guide MiniBar's shape (tier +
 * name header, final-board hex row, expandable scrolling panel)
 * so the float feels identical whichever comp kind is pinned.
 * No favorite star — Double Up has no favorites by design.
 */
@Composable
internal fun DoubleUpMiniBar(
    comp: DuComp,
    expanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    initialScroll: Int = 0,
    onScrollChanged: (String, Int) -> Unit = { _, _ -> },
    onCopy: (String) -> Unit,
    onList: () -> Unit,
    onDock: () -> Unit,
    onStop: () -> Unit,
    stats: StatsData? = null
) {
    // Same hoisting as the guide MiniBar: survives collapse, and
    // the service's saved value seeds it across dock/reopen. The
    // "du:" prefix keeps cluster ids out of guide-slug space.
    val miniScrollState = remember(comp.id) { ScrollState(initialScroll) }
    LaunchedEffect(miniScrollState, comp.id) {
        snapshotFlow { miniScrollState.value }
            .collect { v -> onScrollChanged("du:" + comp.id, v) }
    }
    var drawerUnit by remember(comp.id) { mutableStateOf<UnitEntry?>(null) }
    var itemSheet by remember(comp.id) { mutableStateOf<ItemStat?>(null) }
    val openUnit: (UnitEntry) -> Unit = { u ->
        if (stats?.units?.containsKey(u.icon) == true) drawerUnit = u
    }
    val openItem: (String) -> Unit = { api ->
        stats?.items?.firstOrNull { it.api == api }?.let { itemSheet = it }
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
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TierBadge(comp.tier, 22.dp)
                Spacer(Modifier.width(7.dp))
                Text(
                    comp.name, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.weight(1f, fill = false)
                        .clickable { onToggleExpand() }
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    fmtAvg(comp.avg), fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = LocalAccentGold.current
                )
            }
            Spacer(Modifier.width(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                com.tftcomps.app.ui.guide.MiniButton(onClick = onToggleExpand) {
                    Icon(
                        if (expanded) AppIcons.ChevronUp else AppIcons.ChevronDown,
                        if (expanded) "Collapse panel" else "Expand panel",
                        Modifier.size(17.dp)
                    )
                }
                comp.teamcode?.let { tc ->
                    com.tftcomps.app.ui.guide.MiniButton(onClick = { onCopy(tc) }) {
                        Icon(AppIcons.Copy, "Copy team code", Modifier.size(15.dp))
                    }
                }
                com.tftcomps.app.ui.guide.MiniButton(onClick = onList) {
                    Icon(Icons.Filled.List, "Comp list", Modifier.size(15.dp))
                }
                com.tftcomps.app.ui.guide.MiniButton(onClick = onDock) {
                    Icon(AppIcons.Minus, "Dock panel", Modifier.size(15.dp))
                }
                com.tftcomps.app.ui.guide.MiniButton(onClick = onStop) {
                    Icon(Icons.Filled.Close, "Close panel", Modifier.size(15.dp))
                }
            }
        }
        val board = comp.finalBoard
        if (board != null && board.units.isNotEmpty()) {
            val itemsByUnit = comp.builds.associate { it.name to it.items }
            Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                board.units.forEach { unit ->
                    Box(
                        Modifier.weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        HexUnit(unitPath(unit.icon), unit.cost, 24.dp)
                        val items = itemsByUnit[unit.name].orEmpty()
                        if (items.isNotEmpty()) {
                            Row(
                                Modifier.align(Alignment.BottomCenter)
                                    .offset(y = 4.dp),
                                horizontalArrangement =
                                    Arrangement.spacedBy((-3).dp)
                            ) {
                                items.forEach { item ->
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
        if (expanded) {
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
                DoubleUpSections(comp, onCopy, compact = true, onUnit = openUnit, onItem = openItem)
                Spacer(Modifier.height(16.dp))
            }
        }
    }
    DoubleUpSheets(
        stats, overlay = true, drawerUnit, itemSheet,
        onCloseUnit = { drawerUnit = null },
        onCloseItem = { itemSheet = null },
        onOpenUnit = { entry -> itemSheet = null; drawerUnit = entry }
    )
    }
}