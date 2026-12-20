package com.tftcomps.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One unit on a Double Up board: [name, icon file, cost]. */
data class DuUnit(val name: String, val icon: String, val cost: Int)

/** Most-played board of a comp at one level, with its own stats. */
data class DuBoard(
    val level: Int,
    val units: List<DuUnit>,
    /** [trait api, name, count] rows, strongest first. */
    val traits: List<Triple<String, String, Int>>,
    val avg: Double,
    val games: Int
)

/** Top 3-item build for one unit: [name, icon, item apis, avg, games]. */
data class DuBuild(
    val name: String,
    val icon: String,
    val items: List<String>,
    val avg: Double,
    val games: Int
)

/**
 * One MetaTFT Double Up cluster. Name/tier are derived by the sync
 * script (MetaTFT clusters carry neither); boards are keyed by
 * level and the level-8 board is the comp's identity board.
 */
data class DuComp(
    val id: String,
    val name: String,
    val tier: String,
    val avg: Double,
    val games: Int,
    val boards: List<DuBoard>,
    val builds: List<DuBuild>,
    val teamcode: String?
) {
    val finalBoard: DuBoard?
        get() = boards.firstOrNull { it.level == 8 } ?: boards.lastOrNull()
}

class DoubleUpData(val patch: String, val comps: List<DuComp>)

private fun JSONArray?.duUnits(): List<DuUnit> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { i ->
        val e = optJSONArray(i) ?: return@mapNotNull null
        DuUnit(e.optString(0), e.optString(1), e.optInt(2))
    }
}

fun parseDoubleUp(text: String): DoubleUpData {
    val root = JSONObject(text)
    val comps = mutableListOf<DuComp>()
    val cj = root.optJSONArray("comps")
    if (cj != null) {
        for (i in 0 until cj.length()) {
            val c = cj.getJSONObject(i)
            val boards = mutableListOf<DuBoard>()
            val bj = c.optJSONObject("boards")
            if (bj != null) {
                for (level in bj.keys()) {
                    val b = bj.getJSONObject(level)
                    val traits = mutableListOf<Triple<String, String, Int>>()
                    val tj = b.optJSONArray("traits")
                    if (tj != null) {
                        for (j in 0 until tj.length()) {
                            val t = tj.optJSONArray(j) ?: continue
                            traits.add(
                                Triple(t.optString(0), t.optString(1), t.optInt(2))
                            )
                        }
                    }
                    boards.add(
                        DuBoard(
                            level = level.toIntOrNull() ?: continue,
                            units = b.optJSONArray("units").duUnits(),
                            traits = traits,
                            avg = b.optDouble("avg"),
                            games = b.optInt("games")
                        )
                    )
                }
            }
            boards.sortBy { it.level }
            val builds = mutableListOf<DuBuild>()
            val uj = c.optJSONArray("builds")
            if (uj != null) {
                for (j in 0 until uj.length()) {
                    val e = uj.optJSONArray(j) ?: continue
                    val items = mutableListOf<String>()
                    val ij = e.optJSONArray(2)
                    if (ij != null) {
                        for (k in 0 until ij.length()) items.add(ij.optString(k))
                    }
                    builds.add(
                        DuBuild(
                            name = e.optString(0),
                            icon = e.optString(1),
                            items = items,
                            avg = e.optDouble(3),
                            games = e.optInt(4)
                        )
                    )
                }
            }
            comps.add(
                DuComp(
                    id = c.optString("id"),
                    name = c.optString("name"),
                    tier = c.optString("tier"),
                    avg = c.optDouble("avg"),
                    games = c.optInt("games"),
                    boards = boards,
                    builds = builds,
                    teamcode = c.optString("teamcode").ifBlank { null }
                )
            )
        }
    }
    return DoubleUpData(root.optString("patch", ""), comps)
}

object DoubleUpRepo {
    /** Accept gate: comps present and every comp has a board to
     *  show (a shape change upstream must not blank the menu). */
    private fun usable(d: DoubleUpData): Boolean =
        d.comps.isNotEmpty() && d.comps.all { it.boards.isNotEmpty() }

    private val repo = JsonRepo(
        url = "https://raw.githubusercontent.com/Hyakei/tft-comps-apk/main/doubleup.json",
        cacheName = "cache_doubleup.json",
        etagName = "cache_doubleup.etag",
        bundledAsset = "doubleup.json",
        logLabel = "doubleup",
        parse = ::parseDoubleUp,
        usable = ::usable
    )

    fun loadCached(ctx: Context): DoubleUpData? = repo.loadCached(ctx)
    fun loadBundled(ctx: Context): DoubleUpData? = repo.loadBundled(ctx)
    fun refresh(ctx: Context): RefreshResult<DoubleUpData> = repo.refresh(ctx)
}
