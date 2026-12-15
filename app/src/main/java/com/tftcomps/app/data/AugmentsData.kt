package com.tftcomps.app.data

import android.content.Context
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
    /** Accept gate: tier lists present and every tierlisted augment
     *  has a detail entry (a renamed key upstream must not zero the
     *  lists while passing an augments-only check). */
    private fun usable(d: AugmentTierData): Boolean {
        if (d.augments.isEmpty() || d.lists.isEmpty()) return false
        val listed = d.lists.flatMap { it.tiers.values.flatten() }
        return listed.isNotEmpty() && listed.all { it in d.augments }
    }

    private val repo = JsonRepo(
        url = "https://raw.githubusercontent.com/Hyakei/tft-comps-apk/main/augments.json",
        cacheName = "cache_augments.json",
        etagName = "cache_augments.etag",
        bundledAsset = "augments.json",
        logLabel = "augments",
        parse = ::parseAugments,
        usable = ::usable
    )

    fun loadCached(ctx: Context): AugmentTierData? = repo.loadCached(ctx)
    fun loadBundled(ctx: Context): AugmentTierData? = repo.loadBundled(ctx)
    fun refresh(ctx: Context): RefreshResult<AugmentTierData> = repo.refresh(ctx)
}
