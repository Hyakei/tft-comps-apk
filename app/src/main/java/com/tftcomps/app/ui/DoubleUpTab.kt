package com.tftcomps.app.ui

import com.tftcomps.app.data.*

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.Button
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

/**
 * Double Up menu: MetaTFT clustered comps, not Academy guides, so
 * rows mirror the Comps cards with an AVG chip instead of play
 * style, and the header names the source. Detail state is local (no
 * favorites/recents/overlay): this dataset is reference-only.
 */
@Composable
fun DoubleUpScreen(data: DoubleUpData, onCopy: (String) -> Unit) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = data.comps.firstOrNull { it.id == selectedId }
    if (selected != null) {
        BackHandler { selectedId = null }
        DoubleUpDetail(selected, onCopy)
        return
    }
    LazyColumn(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
 * tier, then comp cards in avg order (the sync pre-sorts).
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
        items(shown, key = { "du-${it.id}" }, contentType = { "du-comp" }) { comp ->
            DoubleUpRow(comp, overlay) { onOpen(comp) }
        }
    }
}

@Composable
private fun AvgChip(avg: Double) {
    Box(
        Modifier.background(
            MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(50)
        ).padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            "AVG ${fmtAvg(avg)}", fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1
        )
    }
}

/**
 * Row styled after the Comps list cards: tier-outlined card, name
 * with an AVG chip where Comps shows its play-style chip, active
 * traits as the subtitle, and the final board in weight-spaced
 * slots so every unit fits the card (fixed-size hexes clipped the
 * 8th unit in the narrower overlay panel).
 */
@Composable
internal fun DoubleUpRow(comp: DuComp, overlay: Boolean = false, onClick: () -> Unit) {
    val tierColor = TIER_COLORS[comp.tier] ?: Color.Gray
    val board = comp.finalBoard
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, tierColor.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = if (overlay) 10.dp else 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                comp.name,
                fontSize = if (overlay) 13.5.sp else 16.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            AvgChip(comp.avg)
        }
        // Subtitle: top active traits (strongest first in the data),
        // games kept at the end so the sample size stays visible.
        val traits = board?.traits.orEmpty().take(3)
            .joinToString(" · ") { (_, name, count) -> "$name $count" }
        Text(
            if (traits.isEmpty()) fmtGames(comp.games)
            else "$traits · ${fmtGames(comp.games)}",
            fontSize = if (overlay) 11.sp else 12.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp)
        )
        if (board != null && board.units.isNotEmpty()) {
            val itemsByUnit = remember(comp) {
                comp.builds.associate { it.name to it.items }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                board.units.forEach { unit ->
                    Box(
                        Modifier.weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        UnitTile(
                            UnitEntry(
                                unit.name, unit.icon,
                                itemsByUnit[unit.name].orEmpty(), unit.cost
                            ),
                            size = if (overlay) 26.dp else 30.dp,
                            showName = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DoubleUpDetail(
    comp: DuComp,
    onCopy: (String) -> Unit,
    // Hoisted by the overlay panel so detail scroll survives
    // dock/reopen like the guide's; main app uses the default.
    scrollState: ScrollState = remember(comp.id) { ScrollState(0) }
) {
    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TierBadge(comp.tier, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    comp.name,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    "Avg ${fmtAvg(comp.avg)} · ${fmtGames(comp.games)} · MetaTFT",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        DoubleUpSections(comp, onCopy)
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * Detail body shared by the main-app detail, the overlay panel
 * detail and the expanded Double Up MiniBar: team code, boards
 * per level with traits, carry builds. Header/scroll belong to
 * the host surface, which differ per window.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DoubleUpSections(comp: DuComp, onCopy: (String) -> Unit) {
    comp.teamcode?.let { code ->
        Spacer(Modifier.height(14.dp))
        Button(onClick = { onCopy(code) }, modifier = Modifier.fillMaxWidth()) {
            Text("Copy team code (level 8 board)")
        }
    }

    comp.boards.forEach { board ->
        Spacer(Modifier.height(20.dp))
        Text(
            "Level ${board.level} board",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            "Avg ${fmtAvg(board.avg)} · ${fmtGames(board.games)}",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            board.units.forEach { unit ->
                UnitTile(
                    UnitEntry(unit.name, unit.icon, emptyList(), unit.cost),
                    size = 54.dp
                )
            }
        }
        if (board.traits.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                board.traits.forEach { (api, name, count) ->
                    TraitChip(api, name, count)
                }
            }
        }
    }

    if (comp.builds.isNotEmpty()) {
        Spacer(Modifier.height(20.dp))
        Text(
            "Carry builds",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(8.dp))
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
    onStop: () -> Unit
) {
    // Same hoisting as the guide MiniBar: survives collapse, and
    // the service's saved value seeds it across dock/reopen. The
    // "du:" prefix keeps cluster ids out of guide-slug space.
    val miniScrollState = remember(comp.id) { ScrollState(initialScroll) }
    LaunchedEffect(miniScrollState, comp.id) {
        snapshotFlow { miniScrollState.value }
            .collect { v -> onScrollChanged("du:" + comp.id, v) }
    }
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
                    .padding(top = 4.dp)
            ) {
                DoubleUpSections(comp, onCopy)
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
