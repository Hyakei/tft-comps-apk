package com.tftcomps.app.data

import android.content.Context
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

/** Little Buddy Bot reference tables (lbb.json): shop/augment odds,
 *  player damage and opening encounter odds for the current set. */
class LbbData(
    val patch: String,
    val source: String,
    val bags: List<ShopBag>,
    val shopLevels: List<ShopLevelOdds>,
    val augmentOdds: List<AugmentOddsRow>,
    val damageBase: List<DamageByStage>,
    val encounters: List<EncounterOdds>
)

private fun JSONArray?.intListOrNulls(): List<Int?> =
    if (this == null) emptyList()
    else (0 until length()).map { if (isNull(it)) null else optInt(it) }

private fun JSONArray?.strList(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { optString(it) }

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
    return LbbData(
        patch = root.optString("patch", ""),
        source = root.optString("source", "Little Buddy Bot"),
        bags = bags,
        shopLevels = levels,
        augmentOdds = combos,
        damageBase = damage,
        encounters = encounters
    )
}

object LbbRepo {
    private const val LBB_URL =
        "https://raw.githubusercontent.com/Hyakei/tft-comps-apk/main/lbb.json"
    private const val CACHE_FILE = "cache_lbb.json"
    private const val ETAG_FILE = "cache_lbb.etag"

    private fun cacheFile(ctx: Context) = File(ctx.filesDir, CACHE_FILE)

    /** Last successfully fetched server payload (see AugmentRepo). */
    fun loadCached(ctx: Context): LbbData? = try {
        val f = cacheFile(ctx)
        if (!f.exists()) null
        else parseLbb(f.readText()).takeIf { it.shopLevels.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    /** Bundled asset — fallback for first install / offline (see AugmentRepo). */
    fun loadBundled(ctx: Context): LbbData? = try {
        val text = ctx.assets.open("lbb.json").bufferedReader().use { it.readText() }
        parseLbb(text)
    } catch (e: Exception) {
        null
    }

    /** Conditional refresh on Dispatchers.IO; Updated only on real change. */
    fun refresh(ctx: Context): RefreshResult<LbbData> =
        RemoteCache.refresh(ctx, LBB_URL, CACHE_FILE, ETAG_FILE, ::parseLbb) {
            it.shopLevels.isEmpty()
        }
}
