package com.tftcomps.app.data

import android.content.Context
import android.util.Log
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Shop odds for one level: per-cost-tier percentages (null = impossible)
 *  plus the XP needed to reach the next level (null at level 3). */
data class ShopLevelOdds(
    val level: Int,
    val xp: Int?,
    val odds: List<Int?>
)

/** One shop pool tier: copies of each unit in the bag and how many
 *  distinct units share them (e.g. "14 + 1 units"). */
data class ShopBag(
    val cost: String,
    val copies: Int,
    val units: String
)

/** One augment-combo row: the tier offered at each of the three augment
 *  slots, the per-slot percentage for that tier, and the overall chance
 *  of the combination. */
data class AugmentOddsRow(
    val tiers: List<String>,
    val slotOdds: List<Int>,
    val odds: Int
)

data class DamageByStage(val stage: Int, val damage: Int)

data class EncounterOdds(
    val pct: Int,
    val name: String,
    val champion: String
)

/** One Prismatic Tour trait row: quest + effect, with the tour
 *  augment's bundled icon file name ("" when unknown). */
data class PrismaticTrait(
    val trait: String,
    val quest: String,
    val effect: String,
    val icon: String
)

/** Collab orb odds for one stage: entries are (percent, orb gold value)
 *  pairs plus the stage's average orb value. */
data class CollabOrbEntry(val pct: Int, val value: Int?)
data class CollabOrbStage(
    val stage: String,
    val avg: Double,
    val entries: List<CollabOrbEntry>
)

/** An 8-Bit high-score threshold and its rewards (text labels). */
data class ScoredReward(val score: Int, val rewards: List<String>)

/** Percent-rolled rewards, used by the True Damage bling tables. */
data class PctRewards(val pct: Int, val rewards: List<String>)
data class BlingTable(val bling: Int, val entries: List<PctRewards>)

/** One Hyperpop hype milestone and its rewards. */
data class HypeMilestone(val hype: Int, val rewards: List<String>)

/** A Hyperpop reward pool: a label (e.g. "5-cost", "Emblem") and its
 *  members; label-only pools (artifact/radiant notes) have none. */
data class RewardPool(val label: String, val members: List<String>)

/** One loot outcome of a Twisted Fate hand: a percent roll, or a
 *  star-level label for the 1/2-of-a-Kind rows (pct null). */
data class HandLoot(val pct: Int?, val label: String?, val rewards: List<String>)
data class TfHand(val hand: String, val loots: List<HandLoot>)

/** Little Buddy Bot reference tables (lbb.json): shop/augment odds,
 *  player damage and opening encounter odds for the current set. */
class LbbData(
    val patch: String,
    val source: String,
    val bags: List<ShopBag>,
    val shopLevels: List<ShopLevelOdds>,
    val augmentOdds: List<AugmentOddsRow>,
    val damageBase: List<DamageByStage>,
    val encounters: List<EncounterOdds>,
    val prismaticTraits: List<PrismaticTrait> = emptyList(),
    val collabOrbs: List<CollabOrbStage> = emptyList(),
    val eightBit: List<ScoredReward> = emptyList(),
    val trueDamage: List<BlingTable> = emptyList(),
    val hyperpopMilestones: List<HypeMilestone> = emptyList(),
    val hyperpopPools: List<RewardPool> = emptyList(),
    val tfNormal: List<TfHand> = emptyList(),
    val tfSpecial: List<TfHand> = emptyList()
)

private fun JSONArray?.intListOrNulls(): List<Int?> =
    if (this == null) emptyList()
    else (0 until length()).map { if (isNull(it)) null else optInt(it) }

private fun JSONArray?.strList(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { optString(it) }

private fun JSONArray?.pctRewardsList(): List<PctRewards> {
    if (this == null) return emptyList()
    return (0 until length()).map { i ->
        val e = getJSONObject(i)
        PctRewards(e.optInt("pct"), e.optJSONArray("rewards").strList())
    }
}

private fun JSONArray?.handLoots(): List<HandLoot> {
    if (this == null) return emptyList()
    return (0 until length()).map { i ->
        val e = getJSONObject(i)
        HandLoot(
            pct = if (e.isNull("pct")) null else e.optInt("pct"),
            label = e.optString("label").ifEmpty { null },
            rewards = e.optJSONArray("rewards").strList()
        )
    }
}

fun parseLbb(text: String): LbbData {
    val root = JSONObject(text)
    val shop = root.optJSONObject("shopOdds") ?: JSONObject()
    val bags = mutableListOf<ShopBag>()
    val bj = shop.optJSONArray("bags")
    if (bj != null) {
        for (i in 0 until bj.length()) {
            val b = bj.getJSONObject(i)
            bags.add(ShopBag(b.optString("cost"), b.optInt("copies"), b.optString("units")))
        }
    }
    val levels = mutableListOf<ShopLevelOdds>()
    val lj = shop.optJSONArray("levels")
    if (lj != null) {
        for (i in 0 until lj.length()) {
            val e = lj.getJSONObject(i)
            levels.add(
                ShopLevelOdds(
                    level = e.optInt("level"),
                    xp = if (e.isNull("xp")) null else e.optInt("xp"),
                    odds = e.optJSONArray("odds").intListOrNulls()
                )
            )
        }
    }
    val combos = mutableListOf<AugmentOddsRow>()
    val cj = root.optJSONArray("augmentOdds")
    if (cj != null) {
        for (i in 0 until cj.length()) {
            val e = cj.getJSONObject(i)
            val slotOdds = e.optJSONArray("slotOdds")
            combos.add(
                AugmentOddsRow(
                    tiers = e.optJSONArray("tiers").strList(),
                    slotOdds = if (slotOdds == null) emptyList()
                    else (0 until slotOdds.length()).map { slotOdds.optInt(it) },
                    odds = e.optInt("odds")
                )
            )
        }
    }
    val damage = mutableListOf<DamageByStage>()
    val dj = root.optJSONObject("playerDamage")?.optJSONArray("base")
    if (dj != null) {
        for (i in 0 until dj.length()) {
            val e = dj.getJSONObject(i)
            damage.add(DamageByStage(e.optInt("stage"), e.optInt("damage")))
        }
    }
    val encounters = mutableListOf<EncounterOdds>()
    val ej = root.optJSONArray("encounters")
    if (ej != null) {
        for (i in 0 until ej.length()) {
            val e = ej.getJSONObject(i)
            encounters.add(
                EncounterOdds(e.optInt("pct"), e.optString("name"), e.optString("champion"))
            )
        }
    }
    val prismatic = mutableListOf<PrismaticTrait>()
    val pj = root.optJSONArray("prismaticTraits")
    if (pj != null) {
        for (i in 0 until pj.length()) {
            val e = pj.getJSONObject(i)
            prismatic.add(
                PrismaticTrait(
                    trait = e.optString("trait"),
                    quest = e.optString("quest"),
                    effect = e.optString("effect"),
                    icon = e.optString("icon")
                )
            )
        }
    }
    val collab = mutableListOf<CollabOrbStage>()
    val co = root.optJSONArray("collabOrbs")
    if (co != null) {
        for (i in 0 until co.length()) {
            val e = co.getJSONObject(i)
            val entries = mutableListOf<CollabOrbEntry>()
            val en = e.optJSONArray("entries")
            if (en != null) {
                for (j in 0 until en.length()) {
                    val ee = en.getJSONObject(j)
                    entries.add(
                        CollabOrbEntry(
                            pct = ee.optInt("pct"),
                            value = if (ee.isNull("value")) null else ee.optInt("value")
                        )
                    )
                }
            }
            collab.add(CollabOrbStage(e.optString("stage"), e.optDouble("avg"), entries))
        }
    }
    val eightBit = mutableListOf<ScoredReward>()
    val eb = root.optJSONArray("eightBit")
    if (eb != null) {
        for (i in 0 until eb.length()) {
            val e = eb.getJSONObject(i)
            eightBit.add(ScoredReward(e.optInt("score"), e.optJSONArray("rewards").strList()))
        }
    }
    val trueDamage = mutableListOf<BlingTable>()
    val td = root.optJSONArray("trueDamage")
    if (td != null) {
        for (i in 0 until td.length()) {
            val e = td.getJSONObject(i)
            trueDamage.add(BlingTable(e.optInt("bling"), e.optJSONArray("entries").pctRewardsList()))
        }
    }
    val milestones = mutableListOf<HypeMilestone>()
    val pools = mutableListOf<RewardPool>()
    val hyper = root.optJSONObject("hyperpop")
    val hj = hyper?.optJSONArray("milestones")
    if (hj != null) {
        for (i in 0 until hj.length()) {
            val e = hj.getJSONObject(i)
            milestones.add(HypeMilestone(e.optInt("hype"), e.optJSONArray("rewards").strList()))
        }
    }
    val hp = hyper?.optJSONArray("pools")
    if (hp != null) {
        for (i in 0 until hp.length()) {
            val e = hp.getJSONObject(i)
            pools.add(RewardPool(e.optString("label"), e.optJSONArray("members").strList()))
        }
    }
    fun parseHands(arr: JSONArray?): List<TfHand> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { i ->
            val e = arr.getJSONObject(i)
            TfHand(e.optString("hand"), e.optJSONArray("loots").handLoots())
        }
    }
    val tfRoot = root.optJSONObject("twistedFate")
    // Special hands store rewards directly instead of loots.
    val tfSpecial = mutableListOf<TfHand>()
    val sp = tfRoot?.optJSONArray("special")
    if (sp != null) {
        for (i in 0 until sp.length()) {
            val e = sp.getJSONObject(i)
            tfSpecial.add(
                TfHand(
                    e.optString("hand"),
                    listOf(HandLoot(null, null, e.optJSONArray("rewards").strList()))
                )
            )
        }
    }
    return LbbData(
        patch = root.optString("patch", ""),
        source = root.optString("source", "Little Buddy Bot"),
        bags = bags,
        shopLevels = levels,
        augmentOdds = combos,
        damageBase = damage,
        encounters = encounters,
        prismaticTraits = prismatic,
        collabOrbs = collab,
        eightBit = eightBit,
        trueDamage = trueDamage,
        hyperpopMilestones = milestones,
        hyperpopPools = pools,
        tfNormal = parseHands(tfRoot?.optJSONArray("normal")),
        tfSpecial = tfSpecial
    )
}

object LbbRepo {
    private const val LBB_URL =
        "https://raw.githubusercontent.com/Hyakei/tft-comps-apk/main/lbb.json"
    private const val CACHE_FILE = "cache_lbb.json"
    private const val ETAG_FILE = "cache_lbb.etag"

    private fun cacheFile(ctx: Context) = File(ctx.filesDir, CACHE_FILE)

    // In-memory copy so reopening the Info tab (or switching its
    // sub-tabs) paints instantly instead of re-reading and re-parsing
    // the payload from disk behind a spinner every time.
    @Volatile
    private var memory: LbbData? = null

    /** Payload already loaded this process, if any (no disk I/O). */
    fun peek(): LbbData? = memory

    /** Drop the process-wide copy after the on-disk cache is cleared, so
     *  the next visit reloads from the bundled asset instead of showing
     *  the stale in-memory payload. */
    fun clearMemory() {
        memory = null
    }

    /** Accept gate: the core odds tables must be present with their
     *  expected shape (newer sections may be empty on older payloads). */
    private fun usable(d: LbbData) =
        d.shopLevels.size >= 8 && d.augmentOdds.size >= 12 && d.encounters.size >= 20


    /** Last successfully fetched server payload (see AugmentRepo). */
    fun loadCached(ctx: Context): LbbData? = memory ?: try {
        val f = cacheFile(ctx)
        if (!f.exists()) null
        else parseLbb(f.readText())
            .takeIf { usable(it) && !RemoteCache.isStale(ctx, CACHE_FILE) }
            ?.also { memory = it }
    } catch (e: Exception) {
        Log.w("TftData", "lbb load failed", e)
        null
    }

    /** Bundled asset — fallback for first install / offline (see AugmentRepo). */
    fun loadBundled(ctx: Context): LbbData? = try {
        val text = ctx.assets.open("lbb.json").bufferedReader().use { it.readText() }
        parseLbb(text).takeIf { usable(it) }?.also { if (memory == null) memory = it }
    } catch (e: Exception) {
        Log.w("TftData", "lbb load failed", e)
        null
    }

    /** Conditional refresh on Dispatchers.IO; Updated only on real change. */
    fun refresh(ctx: Context): RefreshResult<LbbData> =
        RemoteCache.refresh(ctx, LBB_URL, CACHE_FILE, ETAG_FILE, ::parseLbb) {
            !usable(it)
        }.also { r ->
            if (r is RefreshResult.Updated) memory = r.data
        }
}
