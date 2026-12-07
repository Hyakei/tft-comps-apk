package com.tftcomps.app.ui.stats

import java.util.Locale
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

// ---------- Drawer UI ----------

/** S/A/B/C/D badge colours, matching MetaTFT's build tiers. */
fun unitTierColor(tier: String): Color = when (tier) {
    "S" -> Color(0xFFF97B7B)
    "A" -> Color(0xFFF5B971)
    "B" -> Color(0xFFF5E98A)
    "C" -> Color(0xFFE8E986)
    else -> Color(0xFFB7F07B)
}

fun avgColor(avg: Double): Color = when {
    avg < 4.00 -> Color(0xFF4ADE80)
    avg <= 4.35 -> Color(0xFFFACC15)
    else -> Color(0xFFF87171)
}

fun deltaColor(delta: Double): Color =
    if (delta < 0) Color(0xFF4ADE80) else Color(0xFFF87171)

fun fmtDelta(d: Double): String = String.format(Locale.US, "%+.2f", d)
fun fmtPct(d: Double): String = String.format(Locale.US, "%.1f%%", d)
/** Compact game counts: 1.2M / 624.6K / 12,345 — the full form
 *  wrapped the GAMES cell onto two lines in the narrow sheets. */
fun fmtGames(n: Int): String = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 100_000 -> String.format(Locale.US, "%.1fK", n / 1_000.0)
    else -> String.format(Locale.US, "%,d", n)
}
private fun starScale(base: Int, mult: Double): Int = floor(base * mult + 0.5).toInt()

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnitStatsSheet(
    entry: UnitEntry, stats: UnitStats, patch: String,
    overlay: Boolean = false, onClose: () -> Unit
) {
    // overlay sits before onClose on purpose: the trailing lambda
    // at every call site is onClose, and it must stay the last
    // parameter or Kotlin binds it to overlay instead.
    StatsSheetScaffold(onClose = onClose, overlay = overlay) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 340.dp
            val colW = if (compact) 44.dp else 52.dp
            Column(
                Modifier.verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                // Header. The name/badges group is the row's only
                // weighted child, so it spans all the space up to the
                // close button; inside it the name takes whatever the
                // unweighted badges leave (fill = false) and only
                // ellipsizes when it truly runs out of room. (Before,
                // a second weighted Spacer after the badges split the
                // free space in half and names like "Baron Nashor"
                // truncated into the empty half.)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HexUnit(unitPath(entry.icon), stats.cost, 52.dp)
                    Spacer(Modifier.width(10.dp))
                    Row(
                        Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stats.name, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.size(24.dp).clip(CircleShape)
                                .background(Color(0xFFEAB308)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                stats.cost.toString(), fontSize = 13.sp,
                                fontWeight = FontWeight.Bold, color = Color(0xFF111111)
                            )
                        }
                        if (stats.tier != null) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier.clip(RoundedCornerShape(7.dp))
                                    .background(unitTierColor(stats.tier))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    "TIER ${stats.tier}", fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold, color = Color(0xFF14161C)
                                )
                            }
                        }
                    }
                    SheetCloseButton(onClose)
                }
                // Traits — flow so they wrap instead of clipping when narrow
                if (stats.traits.isNotEmpty()) {
                    Spacer(Modifier.height(9.dp))
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)
                    ) {
                        stats.traits.forEach { t ->
                            Row(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (t.api != null) {
                                    AssetImage(
                                        traitPath(t.api), Modifier.size(14.dp).clip(CircleShape),
                                        tint = if (LocalIsDark.current) null else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(
                                    t.name, fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Base stats table
                Row(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.weight(1f))
                    StarHead("★", colW)
                    StarHead("★★", colW)
                    StarHead("★★★", colW)
                }
                StatRow("Health",
                    starScale(stats.hp, 1.0).toString(),
                    starScale(stats.hp, 1.8).toString(),
                    starScale(stats.hp, 3.24).toString(), colW)
                StatRow("Attack Damage",
                    starScale(stats.ad, 1.0).toString(),
                    starScale(stats.ad, 1.5).toString(),
                    starScale(stats.ad, 2.25).toString(), colW)
                StatRow("Attack Speed", null, null,
                    String.format(Locale.US, "%.2f", stats.atkSpeed).trimEnd('0').trimEnd('.'), colW)
                StatRow("Armor", null, null, stats.armor.toString(), colW)
                StatRow("Magic Resist", null, null, stats.mr.toString(), colW)
                StatRow("Mana", null, null,
                    if (stats.mana == null) "—" else "${stats.manaStart}/${stats.mana}", colW)
                StatRow("Range", null, null, stats.range.toString(), colW)

                // Performance
                if (stats.perf != null) {
                    val p = stats.perf
                    Spacer(Modifier.height(14.dp))
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 8.dp, vertical = 12.dp)
                    ) {
                        Text(
                            "PERFORMANCE", fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.fillMaxWidth()) {
                            PerfCell(String.format(Locale.US, "%.2f", p.avg), "AVG PLACE", avgColor(p.avg), Modifier.weight(1f))
                            PerfCell(fmtPct(p.top4), "TOP 4", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                            PerfCell(fmtPct(p.win), "WIN", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                            PerfCell(fmtPct(p.pick), "PICK", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                        }
                    }
                }

                // Best builds
                if (stats.builds.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("Best Builds", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            "BUILD", fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        SheetHead("AVG", Modifier.width(44.dp))
                        if (!compact) {
                            SheetHead("PLACE Δ", Modifier.width(58.dp))
                            SheetHead("FREQ", Modifier.width(96.dp))
                        }
                    }
                    stats.builds.forEach { b ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    b.items.forEach { api ->
                                        AssetImage(
                                            itemPath(api),
                                            Modifier.padding(end = 3.dp).size(26.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Box(
                                        Modifier.size(24.dp).clip(RoundedCornerShape(7.dp))
                                            .background(unitTierColor(b.tier)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            b.tier, fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold, color = Color(0xFF14161C)
                                        )
                                    }
                                    if (compact) {
                                        // AVG shares the icon row, right-aligned,
                                        // instead of floating vertically centered
                                        // against the two-line left column (which
                                        // made the compact row look scattered).
                                        Spacer(Modifier.weight(1f))
                                        Text(
                                            String.format(Locale.US, "%.2f", b.avg), fontSize = 13.sp,
                                            textAlign = TextAlign.End
                                        )
                                    }
                                }
                                if (compact) {
                                    Row(Modifier.padding(top = 3.dp)) {
                                        Text(
                                            fmtDelta(b.delta), fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold, color = deltaColor(b.delta)
                                        )
                                        Text(
                                            " Δ · ${fmtGames(b.games)} · ${fmtPct(b.freq)}",
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            if (!compact) {
                                Text(
                                    String.format(Locale.US, "%.2f", b.avg), fontSize = 13.sp,
                                    textAlign = TextAlign.End, modifier = Modifier.width(44.dp)
                                )
                                Text(
                                    fmtDelta(b.delta), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    color = deltaColor(b.delta), textAlign = TextAlign.End,
                                    modifier = Modifier.width(58.dp)
                                )
                                Text(
                                    "${fmtGames(b.games)} · ${fmtPct(b.freq)}", fontSize = 12.sp,
                                    textAlign = TextAlign.End, modifier = Modifier.width(96.dp)
                                )
                            }
                        }
                    }
                }

                // Best items
                if (stats.items.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("Best Items", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            "ITEM", fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        SheetHead("AVG", Modifier.width(40.dp))
                        if (!compact) {
                            SheetHead("DELTA", Modifier.width(52.dp))
                            SheetHead("PLAY RATE", Modifier.width(62.dp))
                        }
                    }
                    stats.items.forEach { item ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(32.dp).clip(RoundedHexShape)
                                    .background(Color(0xFF7E22CE)),
                                contentAlignment = Alignment.Center
                            ) {
                                AssetImage(
                                    itemPath(item.api),
                                    Modifier.fillMaxSize(0.80f).clip(RoundedHexShape)
                                )
                            }
                            Spacer(Modifier.width(9.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.name, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                if (item.bonus.isNotEmpty()) {
                                    Text(
                                        item.bonus, fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (compact) {
                                    Row(Modifier.padding(top = 2.dp)) {
                                        Text(
                                            fmtDelta(item.delta), fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold, color = deltaColor(item.delta)
                                        )
                                        Text(
                                            " Δ · ${fmtPct(item.play)} play",
                                            fontSize = 11.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Text(
                                String.format(Locale.US, "%.2f", item.avg), fontSize = 13.sp,
                                textAlign = TextAlign.End, modifier = Modifier.width(40.dp)
                            )
                            if (!compact) {
                                Text(
                                    fmtDelta(item.delta), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    color = deltaColor(item.delta), textAlign = TextAlign.End,
                                    modifier = Modifier.width(52.dp)
                                )
                                Text(
                                    fmtPct(item.play), fontSize = 12.5.sp,
                                    textAlign = TextAlign.End, modifier = Modifier.width(62.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    "Performance: MetaTFT · Platinum+ · Patch $patch",
                    fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Base stats & item bonuses: TFT Academy",
                    fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun StarHead(text: String, colW: Dp) {
    Text(
        text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End, modifier = Modifier.width(colW)
    )
}

@Composable
private fun StatRow(label: String, v1: String?, v2: String?, v3: String, colW: Dp) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label, fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        if (v1 != null) {
            Text(
                v1, fontSize = 13.5.sp, textAlign = TextAlign.End,
                maxLines = 1, softWrap = false, modifier = Modifier.width(colW)
            )
        }
        if (v2 != null) {
            Text(
                v2, fontSize = 13.5.sp, textAlign = TextAlign.End,
                maxLines = 1, softWrap = false, modifier = Modifier.width(colW)
            )
        }
        Text(
            v3, fontSize = 13.5.sp, textAlign = TextAlign.End,
            maxLines = 1, softWrap = false, modifier = Modifier.width(colW)
        )
    }
}

@Composable
fun PerfCell(value: String, label: String, color: Color, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color,
            maxLines = 1, softWrap = false
        )
        Text(label, fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
