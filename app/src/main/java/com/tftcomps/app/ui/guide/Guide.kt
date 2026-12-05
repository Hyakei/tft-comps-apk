package com.tftcomps.app.ui.guide

import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*
import com.tftcomps.app.ui.stats.UnitStatsSheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner

// ---------- Guide screen (main app + expanded overlay share this) ----------

@Composable
fun GuideScreen(
    data: CompData,
    name: String,
    tier: String,
    slug: String,
    onOpenComp: (String, String, String) -> Unit,
    onCopy: (String) -> Unit,
    topBar: (@Composable () -> Unit)? = null,
    stats: StatsData? = null,
    onBack: (() -> Unit)? = null,
    onDock: (() -> Unit)? = null,
    onStop: (() -> Unit)? = null
) {
    val guide = data.guides[slug]
    var drawerUnit by remember { mutableStateOf<UnitEntry?>(null) }
    val openUnit: (UnitEntry) -> Unit = { u ->
        if (stats?.units?.containsKey(u.icon) == true) drawerUnit = u
    }
    // Back closes the stats drawer first instead of leaving the guide.
    // Only where a back dispatcher exists (the main activity) — the
    // overlay window provides none, so it is skipped there.
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(enabled = drawerUnit != null) { drawerUnit = null }
    }
    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(18.dp)
    ) {
        if (topBar != null) topBar()
        if (guide == null) {
            Text("Guide not available offline.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        if (onBack != null) {
            Spacer(Modifier.height(38.dp))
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
            val file = guide.thumb.removePrefix("units/")
            val carryCost = (guide.board + guide.pos.flatten()).firstOrNull { it?.icon == file }?.cost ?: 5
            HexUnit(guide.thumb, carryCost, 44.dp)
        }

        // Team code
        if (guide.teamcode != null) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Team Code", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AccentGold, modifier = Modifier.weight(1f))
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
                    Row(
                        Modifier.padding(top = 7.dp),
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
                                .background(Color(0xFF3A3F4D)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                    Box {
                        UnitTile(e, 52.dp)
                        Box(
                            Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp)
                                .clip(CircleShape).background(Color(0xFF3A3F4D))
                                .border(1.dp, Color(0xFF4A5064), CircleShape)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text("Lv ${e.level}", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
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

        // Item priority
        if (guide.iprio.isNotEmpty()) {
            SectionTitle("Item Priority")
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.weight(1f))
                guide.iprio.forEachIndexed { i, api ->
                    if (i > 0) {
                        Text("›", fontSize = 15.sp, color = Color(0xFF8A90A0), modifier = Modifier.padding(horizontal = 5.dp))
                    }
                    AssetImage(itemPath(api), Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
                }
                Spacer(Modifier.weight(1f))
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
    if (onBack != null) {
        Box(
            Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 10.dp)
                .size(30.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable { onBack() },
            contentAlignment = Alignment.Center
        ) {
            Icon(AppIcons.Back, null, Modifier.size(18.dp))
        }
    }
    if (onDock != null || onStop != null) {
        Row(Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 10.dp)) {
            if (onDock != null) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onDock() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.Minus, null, Modifier.size(16.dp))
                }
            }
            if (onDock != null && onStop != null) {
                Spacer(Modifier.width(8.dp))
            }
            if (onStop != null) {
                Box(
                    Modifier.size(30.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onStop() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Close, null, Modifier.size(16.dp))
                }
            }
        }
    }
    val du = drawerUnit
    val duStats = if (du != null) stats?.units?.get(du.icon) else null
    if (du != null && duStats != null && stats != null) {
        UnitStatsSheet(du, duStats, stats.patch) { drawerUnit = null }
    }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AccentGold,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)
    )
}

@Composable
private fun PillButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier.clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}

@Composable
private fun FlowTiles(
    units: List<UnitEntry>,
    size: androidx.compose.ui.unit.Dp,
    onUnit: ((UnitEntry) -> Unit)? = null
) {
    // Simple wrapping flow: chunk by available width using rows of 5.
    Column {
        units.chunked(5).forEach { rowUnits ->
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

private val TRAIT_LEVEL_COLORS = listOf(
    Color(0xFF2C3242), Color(0xFFB0763A), Color(0xFF7D8AA0),
    Color(0xFFC9D4E0), Color(0xFFE5C15A), Color(0xFFEAB308)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TraitChips(traits: List<TraitEntry>) {
    // FlowRow: chips keep their natural width and wrap as whole chips —
    // the old fixed 3-per-row chunking squeezed long names ("Bodyguard")
    // until the text itself wrapped inside the chip.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        traits.forEach { t ->
            val border = TRAIT_LEVEL_COLORS.getOrElse(t.level) { TRAIT_LEVEL_COLORS[0] }
            Row(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, border, RoundedCornerShape(8.dp))
                    .padding(start = 4.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssetImage(traitPath(t.api), Modifier.size(20.dp).clip(CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(t.name, fontSize = 12.sp, color = Color(0xFFB9C0CE), maxLines = 1)
                Spacer(Modifier.width(4.dp))
                Text(t.count.toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PositioningBoard(guide: Guide, onUnit: (UnitEntry) -> Unit = {}) {
    val ctx = LocalContext.current
    var namesOn by remember { mutableStateOf(Prefs.boardNames(ctx)) }
    val unlockNames = remember(guide) { guide.unlock.map { it.name }.toSet() }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.weight(1f))
        Text("Show names", fontSize = 12.5.sp, color = Color(0xFFCFD4DE))
        Spacer(Modifier.width(8.dp))
        Switch(checked = namesOn, onCheckedChange = { namesOn = it })
        Spacer(Modifier.weight(1f))
    }
    // The board sits on its own near-black panel, like the site.
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF121212)).padding(10.dp)
    ) {
        // Board geometry from the site's formulas:
        //   H = W x 1.1547, gap G = 0.11W, column pitch = W + G,
        //   even-row offset = half the column pitch,
        //   row pitch = 0.75H + 0.866G (rows pulled up -0.25H + 0.866G).
        // Total span of an offset row: 0.5(W+G) + 7W + 6G = 8.215W.
        val w = maxWidth / 8.215f
        val h = w * 1.155f
        val g = w * 0.11f
        val colPitch = w + g
        val rowPitch = h * 0.75f + g * 0.866f
        Box(
            Modifier.fillMaxWidth()
                .height(h + rowPitch * (guide.pos.size - 1) + h * 0.22f)
        ) {
            // Bottom row first, so upper rows (and their item fans) draw
            // on top where the rows interlock.
            guide.pos.indices.reversed().forEach { r ->
                val row = guide.pos[r]
                Row(
                    Modifier.offset(
                        x = if (r % 2 == 1) colPitch / 2 else 0.dp,
                        y = rowPitch * r
                    )
                ) {
                    row.forEach { cell ->
                        Box(Modifier.width(colPitch)) {
                            if (cell == null) {
                                // Empty hex: solid fill, no outline.
                                Box(
                                    Modifier.width(w).height(h)
                                        .clip(RoundedHexShape)
                                        .background(Color(0xFF262629))
                                )
                            } else {
                                Box(
                                    Modifier.width(w).height(h)
                                        .clickable { onUnit(cell) }
                                ) {
                                    HexUnit(
                                        unitPath(cell.icon), cell.cost, w,
                                        unlockBadge = unlockNames.contains(cell.name),
                                        shape = RoundedHexShape, inner = 0.93f
                                    )
                                    // Vignette over the portrait's lower
                                    // half, under the name.
                                    Box(
                                        Modifier.align(Alignment.Center)
                                            .size(w * 0.93f, h * 0.93f)
                                            .clip(RoundedHexShape)
                                            .background(
                                                Brush.verticalGradient(
                                                    colorStops = arrayOf(
                                                        0f to Color.Transparent,
                                                        0.45f to Color.Transparent,
                                                        0.7525f to Color(0x33000000),
                                                        1f to Color(0xBF000000)
                                                    )
                                                )
                                            )
                                    )
                                    if (cell.items.isNotEmpty()) {
                                        // V-fan: mini hexagons hugging the
                                        // bottom diagonals — the middle one
                                        // centred on the bottom vertex, the
                                        // side ones raised 0.12H up the
                                        // diagonal edges, edges touching.
                                        val iw = w * 0.36f
                                        val ih = iw * 1.155f
                                        val sideY = ih * 0.5f - h * 0.12f
                                        val placed = when (cell.items.size) {
                                            1 -> listOf(
                                                Triple(cell.items[0], 0.dp, ih * 0.5f)
                                            )
                                            2 -> listOf(
                                                Triple(cell.items[0], -(w * 0.34f), sideY),
                                                Triple(cell.items[1], w * 0.34f, sideY)
                                            )
                                            else -> listOf(
                                                Triple(cell.items[0], -(w * 0.34f), sideY),
                                                Triple(cell.items[1], 0.dp, ih * 0.5f),
                                                Triple(cell.items[2], w * 0.34f, sideY)
                                            )
                                        }
                                        placed.forEach { (api, xo, yo) ->
                                            Box(
                                                Modifier.align(Alignment.BottomCenter)
                                                    .offset(x = xo, y = yo)
                                                    .size(iw, ih).clip(RoundedHexShape)
                                                    .background(Color(0xFF7E22CE)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AssetImage(
                                                    itemPath(api),
                                                    Modifier.fillMaxSize(0.80f)
                                                        .clip(RoundedHexShape)
                                                )
                                            }
                                        }
                                    }
                                    if (namesOn) {
                                        Text(
                                            cell.name,
                                            fontSize = with(LocalDensity.current) {
                                                (w * if (cell.name.length >= 7) 0.19f else 0.24f).toSp()
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = (-0.02f).em,
                                            color = Color.White,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(
                                                shadow = Shadow(
                                                    Color.Black.copy(alpha = 0.95f),
                                                    Offset(0f, 1.5f), 4f
                                                )
                                            ),
                                            modifier = Modifier.fillMaxWidth()
                                                .padding(horizontal = 2.dp)
                                                .align(Alignment.Center)
                                                .offset(y = h * 0.08f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The site's tips arrive as simple <h4>/<p> HTML; render them natively. */
@Composable
private fun BodySections(body: String) {
    if (body.isBlank()) return
    val parts = remember(body) {
        val out = mutableListOf<Pair<Boolean, String>>()
        val re = Regex("<(h4|p)>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL)
        for (m in re.findAll(body)) {
            val text = m.groupValues[2]
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
                .trim()
            if (text.isNotEmpty()) out.add((m.groupValues[1] == "h4") to text)
        }
        out
    }
    Column {
        parts.forEach { (isHead, text) ->
            if (isHead) {
                SectionTitle(text)
            } else {
                Text(text, fontSize = 14.sp, lineHeight = 21.sp, color = Color(0xFFDDE2EC), modifier = Modifier.padding(bottom = 6.dp))
            }
        }
    }
}

// ---------- Overlay mini bar ----------

@Composable
fun MiniBar(
    data: CompData,
    name: String,
    tier: String,
    slug: String,
    onExpand: () -> Unit,
    onCopy: (String) -> Unit,
    onList: () -> Unit,
    onDock: () -> Unit,
    onStop: () -> Unit
) {
    val guide = data.guides[slug]
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TierBadge(tier, 22.dp)
            Spacer(Modifier.width(7.dp))
            Text(
                name, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).clickable { onExpand() }
            )
            if (guide?.play != null) {
                Spacer(Modifier.width(7.dp))
                PlayChip(guide.play)
            }
            Spacer(Modifier.weight(1f))
            MiniButton(onClick = onExpand) {
                Icon(AppIcons.Expand, null, Modifier.size(14.dp))
            }
            val tc = guide?.teamcode
            if (tc != null) {
                MiniButton(onClick = { onCopy(tc) }) {
                    Icon(AppIcons.Copy, null, Modifier.size(13.dp))
                }
            }
            MiniButton(onClick = onList) {
                Icon(Icons.Filled.List, null, Modifier.size(15.dp))
            }
            MiniButton(onClick = onDock) {
                Icon(AppIcons.Minus, null, Modifier.size(14.dp))
            }
            MiniButton(onClick = onStop) {
                Icon(Icons.Filled.Close, null, Modifier.size(14.dp))
            }
        }
        if (guide != null && guide.board.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
                guide.board.forEach { e ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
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
    }
}

@Composable
private fun MiniButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.padding(start = 5.dp).size(28.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { content() }
}
