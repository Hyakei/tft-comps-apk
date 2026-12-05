package com.tftcomps.app.ui.guide

import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*
import com.tftcomps.app.ui.stats.UnitStatsSheet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Lock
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
internal fun SectionTitle(text: String) {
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
