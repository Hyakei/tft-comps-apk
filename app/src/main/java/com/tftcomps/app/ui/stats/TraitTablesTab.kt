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
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Little Buddy Bot trait tables: Prismatic Tour quests, Collab orb
 * odds, 8-Bit high scores, True Damage bling loot, Hyperpop hype
 * milestones and Twisted Fate hands. Loads the same lbb.json cache →
 * bundled → refresh chain as the Odds tab.
 */
@Composable
fun TraitTablesTab() {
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

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (d.prismaticTraits.isNotEmpty()) {
            OddsSectionTitle("Prismatic Traits")
            OddsCard {
                d.prismaticTraits.forEachIndexed { i, t ->
                    if (i > 0) OddsDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 9.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (t.icon.isNotEmpty()) {
                            AssetImage(
                                augmentPath(t.icon.removeSuffix(".webp")),
                                Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                t.trait, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (t.quest.isNotEmpty()) {
                                Text(
                                    t.quest, fontSize = 12.5.sp, lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            if (t.effect.isNotEmpty()) {
                                Text(
                                    t.effect, fontSize = 12.5.sp, lineHeight = 17.sp,
                                    color = LocalAccentGold.current,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (d.collabOrbs.isNotEmpty()) {
            OddsSectionTitle("Collab Orb Odds")
            OddsCard {
                d.collabOrbs.forEachIndexed { i, st ->
                    if (i > 0) OddsDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 7.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                st.stage, fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                st.entries.joinToString("   ") { e ->
                                    "${e.pct}% · ${e.value ?: "?"}g"
                                },
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Text(
                            "avg ${st.avg}", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                            color = LocalAccentGold.current
                        )
                    }
                }
            }
        }

        if (d.eightBit.isNotEmpty()) {
            OddsSectionTitle("8-Bit High Score")
            Text(
                "Rewards for beating each score threshold (Miss Fortune damage counts ×3).",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            OddsCard {
                d.eightBit.forEachIndexed { i, e ->
                    if (i > 0) OddsDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            formatIntWithCommas(e.score), fontSize = 13.sp,
                            fontWeight = FontWeight.Bold, color = LocalAccentGold.current,
                            modifier = Modifier.width(92.dp)
                        )
                        Text(
                            e.rewards.joinToString(" · "), fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (d.trueDamage.isNotEmpty()) {
            OddsSectionTitle("True Damage — Bling")
            d.trueDamage.forEach { table ->
                Text(
                    "${table.bling} Bling", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
                )
                OddsCard {
                    table.entries.forEachIndexed { i, e ->
                        if (i > 0) OddsDivider()
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                "${e.pct}%", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                color = LocalAccentGold.current,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(48.dp)
                            )
                            Text(
                                e.rewards.joinToString(" · "), fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (d.hyperpopMilestones.isNotEmpty()) {
            OddsSectionTitle("Hyperpop — Hype Milestones")
            OddsCard {
                d.hyperpopMilestones.forEachIndexed { i, m ->
                    if (i > 0) OddsDivider()
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            formatIntWithCommas(m.hype), fontSize = 13.sp,
                            fontWeight = FontWeight.Bold, color = LocalAccentGold.current,
                            modifier = Modifier.width(70.dp)
                        )
                        Text(
                            m.rewards.joinToString(" · "), fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (d.hyperpopPools.isNotEmpty()) {
                    OddsDivider()
                    Spacer(Modifier.height(8.dp))
                    d.hyperpopPools.forEach { pool ->
                        val text = if (pool.members.isEmpty()) pool.label
                        else "${pool.label}: ${pool.members.joinToString(", ")}"
                        Text(
                            text, fontSize = 12.sp, lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 1.dp)
                        )
                    }
                }
            }
        }

        if (d.tfNormal.isNotEmpty()) {
            OddsSectionTitle("Twisted Fate — Hands")
            OddsCard {
                d.tfNormal.forEachIndexed { i, h ->
                    if (i > 0) OddsDivider()
                    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                        Text(
                            h.hand, fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                            color = LocalAccentGold.current
                        )
                        h.loots.forEach { loot ->
                            if (loot.rewards.isEmpty() && loot.label != null) {
                                Text(
                                    loot.label, fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            } else {
                                val prefix = when {
                                    loot.pct != null -> "${loot.pct}% → "
                                    loot.label != null -> "${loot.label} "
                                    else -> ""
                                }
                                Text(
                                    prefix + loot.rewards.joinToString(" · "),
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (d.tfSpecial.isNotEmpty()) {
                Text(
                    "Special hands", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                )
                OddsCard {
                    d.tfSpecial.forEachIndexed { i, h ->
                        if (i > 0) OddsDivider()
                        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                            Text(
                                h.hand, fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                                color = LocalAccentGold.current
                            )
                            val rewards = h.loots.flatMap { it.rewards }
                            if (rewards.isNotEmpty()) {
                                Text(
                                    rewards.joinToString(" · "), fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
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

private fun formatIntWithCommas(v: Int): String {
    val s = v.toString()
    val sb = StringBuilder()
    var count = 0
    for (i in s.length - 1 downTo 0) {
        sb.append(s[i])
        count++
        if (count % 3 == 0 && i > 0) sb.append(',')
    }
    return sb.reverse().toString()
}
