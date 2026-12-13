package com.tftcomps.app.data

import android.content.Context
import android.util.Log
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** One augment's static details from PocketBase (better_augments). */
data class AugmentInfo(
    val api: String,
    val name: String,
    val description: String,
    /** Stage(s) this augment is offered at, e.g. ["2-1"]; may be empty. */
    val stages: List<String>,
    /** Rarity tier: 1=Silver, 2=Gold, 3=Prismatic. */
    val rarity: Int
)

/** One tier list: a rarity × stage slice, tiers S/A/B/C of apiNames. */
data class AugmentList(
    val rarity: Int,
    val stage: String,
    val tiers: Map<String, List<String>>
)

class AugmentTierData(
    val patch: String,
    val lists: List<AugmentList>,
    val augments: Map<String, AugmentInfo>
)

private fun JSONArray?.augStrings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { getString(it) }

fun parseAugments(text: String): AugmentTierData {
    val root = JSONObject(text)
    val lists = mutableListOf<AugmentList>()
    val lj = root.optJSONArray("lists")
    if (lj != null) {
        for (i in 0 until lj.length()) {
            val e = lj.getJSONObject(i)
            val tiers = LinkedHashMap<String, List<String>>()
            val tj = e.optJSONObject("tiers")
            if (tj != null) {
                for (tier in tj.keys()) {
                    tiers[tier] = tj.optJSONArray(tier).augStrings()
                }
            }
            lists.add(
                AugmentList(
                    rarity = e.optInt("rarity", 0),
                    stage = e.optString("stage"),
                    tiers = tiers
                )
            )
        }
    }
    val augments = LinkedHashMap<String, AugmentInfo>()
    val aj = root.optJSONObject("augments")
    if (aj != null) {
        for (api in aj.keys()) {
            val a = aj.getJSONObject(api)
            augments[api] = AugmentInfo(
                api = api,
                name = a.optString("name", api),
                description = a.optString("description"),
                stages = a.optJSONArray("stages").augStrings(),
                rarity = a.optInt("rarity", 0)
            )
        }
    }
    return AugmentTierData(root.optString("patch", ""), lists, augments)
}

object AugmentRepo {
    private const val AUGMENTS_URL =
        "https://raw.githubusercontent.com/Hyakei/tft-comps-apk/main/augments.json"
    private const val CACHE_FILE = "cache_augments.json"
    private const val ETAG_FILE = "cache_augments.etag"

    private fun cacheFile(ctx: Context) = File(ctx.filesDir, CACHE_FILE)

    /** Accept gate: tier lists present and every tierlisted augment
     *  has a detail entry (a renamed key upstream must not zero the
     *  lists while passing an augments-only check). */
    private fun usable(d: AugmentTierData): Boolean {
        if (d.augments.isEmpty() || d.lists.isEmpty()) return false
        val listed = d.lists.flatMap { it.tiers.values.flatten() }
        return listed.isNotEmpty() && listed.all { it in d.augments }
    }


    /** Last successfully fetched server payload (see StatsRepo). */
    fun loadCached(ctx: Context): AugmentTierData? = try {
        val f = cacheFile(ctx)
        if (!f.exists()) null
        // No staleness gate here: a >24h cache is still newer
        // than the bundled asset it would fall back to, so
        // rejecting it offline showed older data than the
        // phone already had. Staleness only forces an
        // unconditional refresh (RemoteCache), not display.
        else parseAugments(f.readText()).takeIf { usable(it) }
    } catch (e: Exception) {
        Log.w("TftData", "augments load failed", e)
        null
    }

    /** Bundled asset — fallback for first install / offline (see StatsRepo). */
    fun loadBundled(ctx: Context): AugmentTierData? = try {
        val text = ctx.assets.open("augments.json").bufferedReader().use { it.readText() }
        parseAugments(text).takeIf { usable(it) }
    } catch (e: Exception) {
        Log.w("TftData", "augments load failed", e)
        null
    }

    /** Conditional refresh on Dispatchers.IO; Updated only on real change. */
    fun refresh(ctx: Context): RefreshResult<AugmentTierData> =
        RemoteCache.refresh(ctx, AUGMENTS_URL, CACHE_FILE, ETAG_FILE, ::parseAugments) {
            !usable(it)
        }
}
