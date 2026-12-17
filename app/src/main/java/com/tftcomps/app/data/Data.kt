package com.tftcomps.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections

// ---------- Current set: THE single place to change on rollover ----------

/** Mirror of SET in scripts/common.py. UI labels and comp slugs
 *  derive from this instead of hardcoding the set number (audit
 *  2026-12-16). Editorial per-set data (PARENT_INFO below) still
 *  needs a human pass on rollover. */
object SetConfig {
    const val SET = 19
    const val LABEL = "Set $SET"
    const val SLUG_PREFIX = "set-$SET-"
    fun slug(name: String) = SLUG_PREFIX + name
}

// ---------- Shared constants (same values the web UI used) ----------

val TIER_COLORS = mapOf(
    "S" to Color(0xFFFE3E4B), "A" to Color(0xFFFF8D1B), "B" to Color(0xFFF2E82F),
    "C" to Color(0xFFB7FF3B), "X" to Color(0xFF0D9488)
)

fun ringColor(cost: Int): Color = when (cost) {
    2 -> Color(0xFF22C55E)
    3 -> Color(0xFF0090FF)
    4 -> Color(0xFFA855F7)
    5 -> Color(0xFFEAB308)
    6 -> Color(0xFFE879C6)
    7 -> Color(0xFFADD8E6)
    8, 11 -> Color(0xFFEAB308)
    else -> Color(0xFFACACAC)
}

/** Family parents whose name/tier may be missing from the tier list
 *  (e.g. Foxtrot Ahri, whose main-list slot belongs to Ahri Alune). */
val PARENT_INFO = mapOf(
    SetConfig.slug("foxtrot-ahri") to ("Foxtrot Ahri" to "A"),
    SetConfig.slug("goth-baddie") to ("Goth Baddie" to "A"),
    SetConfig.slug("ad-juggs-vayne") to ("AD Juggs Vayne" to "A"),
    SetConfig.slug("pentakayle") to ("Pentakayle" to "A"),
    SetConfig.slug("beach-rock") to ("Beach Rock" to "A"),
    SetConfig.slug("draven-viego") to ("Draven Viego" to "B"),
    SetConfig.slug("ap-juggs-yuumi") to ("AP Juggs Yuumi" to "B")
)

// ---------- Models ----------

data class UnitEntry(
    val name: String,
    val icon: String,
    val items: List<String>,
    val cost: Int,
    val stars: Int = 0,
    val level: Int = 0
)

data class UnlockEntry(val name: String, val icon: String, val cost: Int, val cond: String)

data class TraitEntry(val api: String, val name: String, val count: Int, val level: Int)

class Guide(
    val slug: String,
    val style: String,
    val hard: Boolean,
    val thumb: String,
    val teamcode: String?,
    val play: String?,
    /** Sub-rating letter (A/B/C) for X Tier comps, from Academy's sticker field. */
    val xbadge: String?,
    val reqaug: Pair<String, String>?,
    val unlock: List<UnlockEntry>,
    val board: List<UnitEntry>,
    val early: List<UnitEntry>,
    val flex: List<UnitEntry>,
    val alt: List<UnitEntry>,
    val lvlup: List<UnitEntry>,
    val pos: List<List<UnitEntry?>>,
    val iprio: List<String>,
    val traits: List<TraitEntry>,
    val body: String,
    /** Recommended augment apiNames in Academy's order (may be empty). */
    val augs: List<String> = emptyList(),
    /** Augment type tags for the guide (e.g. ECON, ITEMS, COMBAT). */
    val augTypes: List<String> = emptyList()
)

class CompData(
    val patch: String,
    /** [tier, [[name, slug], ...]] in display order. */
    val tiers: List<Pair<String, List<Pair<String, String>>>>,
    val guides: Map<String, Guide>,
    /** parent slug -> [name, tier, slug] variants. */
    val subs: Map<String, List<Triple<String, String, String>>>
) {
    /** The family (parent + variants) a comp belongs to, as
     *  [name, tier, slug] entries including itself, or null. */
    fun familyOf(name: String, tier: String, slug: String): List<Triple<String, String, String>>? {
        // subs entries are the family's public members with real
        // Academy title/tier, parent included when public (sync
        // script). Return them as-is: synthesizing a parent row
        // here resurrected non-public parents with a stale
        // hardcoded tier (Foxtrot Ahri showed as A in 19.2 while
        // Academy had it non-public B). Old bundled data lacks
        // the parent entry; prepend self only in that case.
        subs[slug]?.let { entries ->
            return if (entries.any { it.third == slug }) entries
            else listOf(Triple(name, tier, slug)) + entries
        }
        for ((_, variants) in subs) {
            if (variants.any { it.third == slug }) return variants
        }
        return null
    }

    /** Resolve any guide slug to its [name, tier, slug], or null.
     *  Tier-list comps resolve from [tiers]; sub-comp variants and
     *  family parents are deliberately absent from the tier list,
     *  so they resolve from [subs] / [PARENT_INFO] instead.
     *  (Searching tiers alone made tapping a Sub Comp row in the
     *  main app fall back to the list.) */
    fun resolve(slug: String): Triple<String, String, String>? {
        for ((tier, comps) in tiers) {
            comps.firstOrNull { it.second == slug }
                ?.let { return Triple(it.first, tier, slug) }
        }
        for ((parent, variants) in subs) {
            variants.firstOrNull { it.third == slug }?.let { return it }
            if (parent == slug) {
                PARENT_INFO[parent]?.let { return Triple(it.first, it.second, slug) }
            }
        }
        return null
    }
}

// ---------- Parsing (org.json; data.json is generated by our pipeline) ----------

// Lenient by design: one malformed entry is skipped, never allowed to
// sink the whole payload (the strictness lives in validate_data.py and
// in each repo's usable() gate, which decides accept-vs-reject).
private fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { optString(it) }

private fun unitFrom(a: JSONArray, itemsIdx: Int, costIdx: Int, starsIdx: Int = -1, levelIdx: Int = -1) =
    UnitEntry(
        name = a.optString(0),
        icon = a.optString(1),
        items = a.optJSONArray(itemsIdx)?.strings() ?: emptyList(),
        cost = a.optInt(costIdx, 0),
        stars = if (starsIdx >= 0) a.optInt(starsIdx, 0) else 0,
        level = if (levelIdx >= 0) a.optInt(levelIdx, 0) else 0
    )

private fun units(arr: JSONArray?, itemsIdx: Int, costIdx: Int): List<UnitEntry> =
    if (arr == null) emptyList()
    else (0 until arr.length()).mapNotNull { arr.optJSONArray(it)?.let { u -> unitFrom(u, itemsIdx, costIdx) } }

fun parseCompData(text: String): CompData {
    val root = JSONObject(text)
    val tiers = mutableListOf<Pair<String, List<Pair<String, String>>>>()
    val tj = root.optJSONArray("tiers") ?: JSONArray()
    for (i in 0 until tj.length()) {
        val pair = tj.optJSONArray(i) ?: continue
        val comps = mutableListOf<Pair<String, String>>()
        val cj = if (pair.length() > 1) pair.optJSONArray(1) else null
        if (cj != null) {
            for (j in 0 until cj.length()) {
                val c = cj.optJSONArray(j) ?: continue
                val slug = c.optString(1)
                if (slug.isNotBlank()) comps.add(c.optString(0) to slug)
            }
        }
        tiers.add(pair.optString(0) to comps)
    }
    val guides = LinkedHashMap<String, Guide>()
    val gj = root.optJSONObject("guides") ?: JSONObject()
    for (slug in gj.keys()) {
        val g = gj.optJSONObject(slug) ?: continue
        val pos = mutableListOf<List<UnitEntry?>>()
        val pj = g.optJSONArray("pos")
        if (pj != null) {
            for (r in 0 until pj.length()) {
                val row = pj.optJSONArray(r) ?: continue
                pos.add((0 until row.length()).map { c ->
                    if (row.isNull(c)) null
                    else row.optJSONArray(c)?.let { unitFrom(it, 2, 3, starsIdx = 4) }
                })
            }
        }
        val req = g.optJSONArray("reqaug")
        guides[slug] = Guide(
            slug = slug,
            style = g.optString("style"),
            hard = g.optBoolean("hard", false),
            thumb = g.optString("thumb"),
            teamcode = g.optString("teamcode").ifEmpty { null },
            play = g.optString("play").ifEmpty { null },
            xbadge = g.optString("xbadge").ifEmpty { null },
            reqaug = if (req != null && req.length() >= 2) req.optString(0) to req.optString(1) else null,
            unlock = g.optJSONArray("unlock")?.let { ua ->
                (0 until ua.length()).mapNotNull { i ->
                    ua.optJSONArray(i)?.let { u ->
                        UnlockEntry(u.optString(0), u.optString(1), u.optInt(2, 0), u.optString(3))
                    }
                }
            } ?: emptyList(),
            board = units(g.optJSONArray("board"), 2, 3),
            early = units(g.optJSONArray("early"), 2, 3),
            flex = units(g.optJSONArray("flex"), 2, 3),
            alt = units(g.optJSONArray("alt"), 2, 3),
            lvlup = g.optJSONArray("lvlup")?.let { la ->
                (0 until la.length()).mapNotNull { i ->
                    la.optJSONArray(i)?.let { unitFrom(it, 3, 4, levelIdx = 2) }
                }
            } ?: emptyList(),
            pos = pos,
            iprio = g.optJSONArray("iprio")?.strings() ?: emptyList(),
            traits = g.optJSONArray("traits")?.let { ta ->
                (0 until ta.length()).mapNotNull { i ->
                    ta.optJSONArray(i)?.let { t ->
                        TraitEntry(t.optString(0), t.optString(1), t.optInt(2, 0), t.optInt(3, 0))
                    }
                }
            } ?: emptyList(),
            body = g.optString("body"),
            augs = g.optJSONArray("augs")?.strings() ?: emptyList(),
            augTypes = g.optJSONArray("augTypes")?.strings() ?: emptyList()
        )
    }
    val subs = LinkedHashMap<String, List<Triple<String, String, String>>>()
    val sj = root.optJSONObject("subs")
    if (sj != null) {
        for (parent in sj.keys()) {
            val va = sj.optJSONArray(parent) ?: continue
            subs[parent] = (0 until va.length()).mapNotNull { i ->
                va.optJSONArray(i)?.let { v -> Triple(v.optString(0), v.optString(1), v.optString(2)) }
            }
        }
    }
    return CompData(root.optString("patch", ""), tiers, guides, subs)
}

// ---------- Loading: bundled fallback + live sync from the repo ----------

/** Outcome of a background refresh against the server copy. */
sealed interface RefreshResult<out T> {
    /** The payload changed: cache updated, [data] should replace the UI's. */
    data class Updated<T>(val data: T) : RefreshResult<T>
    /** The payload is byte-identical to the cache — keep the UI as-is. */
    object UpToDate : RefreshResult<Nothing>
    /** Network or parse failure — keep whatever the UI already shows. */
    object Failed : RefreshResult<Nothing>
}

object DataRepo {
    /** Accept gate for cached/bundled/refreshed payloads: guides AND
     *  tiers must be present, so a schema-drifted payload that parses
     *  to empties is rejected instead of replacing good data. */
    private fun usable(d: CompData) = d.guides.isNotEmpty() && d.tiers.isNotEmpty()

    private val repo = JsonRepo(
        url = "https://raw.githubusercontent.com/Hyakei/tft-comps-apk/main/data.json",
        cacheName = "cache_data.json",
        etagName = "cache_data.etag",
        bundledAsset = "data.json",
        logLabel = "data",
        parse = ::parseCompData,
        usable = ::usable
    )

    fun loadCached(ctx: Context): CompData? = repo.loadCached(ctx)
    fun loadBundled(ctx: Context): CompData? = repo.loadBundled(ctx)
    fun refresh(ctx: Context): RefreshResult<CompData> = repo.refresh(ctx)
}

// ---------- Icon bitmaps from assets, with a small memory cache ----------

object IconCache {
    // Bounded LRU sized in KB from the app's memory class, capped so
    // the overlay process stays lean: 1/16 of max memory, 4–16 MB.
    private val maxKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 16L)
        .toInt().coerceIn(4096, 16384)

    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    // Paths known not to exist in assets — never retried on disk.
    private val missing: MutableSet<String> =
        Collections.synchronizedSet(HashSet<String>())

    fun peek(path: String): Bitmap? = cache.get(path)

    fun load(ctx: Context, path: String): Bitmap? {
        cache.get(path)?.let { return it }
        if (missing.contains(path)) return null
        val bmp = try {
            // Downsample oversized sources to at most ~512px: icons are
            // displayed at <=60dp, full-size decodes just burn the LRU.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
            val opts = BitmapFactory.Options().apply {
                var sample = 1
                var w = bounds.outWidth
                var h = bounds.outHeight
                while (w > 512 || h > 512) {
                    sample *= 2
                    w /= 2
                    h /= 2
                }
                inSampleSize = sample
            }
            ctx.assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            null
        }
        if (bmp != null) cache.put(path, bmp) else {
            // Cap the negative cache: a long session probing many
            // bad paths must not grow it without bound.
            if (missing.size > 512) missing.clear()
            missing.add(path)
        }
        return bmp
    }
}
