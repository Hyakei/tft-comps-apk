package com.tftcomps.app.data

import android.content.Context

/** User preferences, stored in SharedPreferences ("settings"). */
object Prefs {
    private const val FILE = "settings"
    const val AUTO_FLOAT = "auto_float"
    const val MONET = "monet"
    const val BOARD_NAMES = "board_names"
    const val AUTO_SYNC = "auto_sync"
    const val OVERLAY_OPACITY = "overlay_opacity"
    const val HIDE_OVERLAY_IN_APP = "hide_overlay_in_app"
    const val COMPACT_MODE = "compact_mode"

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun get(ctx: Context, key: String, def: Boolean): Boolean =
        try {
            sp(ctx).getBoolean(key, def)
        } catch (e: ClassCastException) {
            def
        }

    fun set(ctx: Context, key: String, value: Boolean) {
        sp(ctx).edit().putBoolean(key, value).apply()
    }

    fun setString(ctx: Context, key: String, value: String) {
        sp(ctx).edit().putString(key, value).apply()
    }

    fun getString(ctx: Context, key: String, def: String = ""): String =
        try {
            sp(ctx).getString(key, def) ?: def
        } catch (e: ClassCastException) {
            def
        }

    fun autoFloat(ctx: Context) = get(ctx, AUTO_FLOAT, false)
    fun monet(ctx: Context) = get(ctx, MONET, true)
    fun boardNames(ctx: Context) = get(ctx, BOARD_NAMES, false)
    fun autoSync(ctx: Context) = get(ctx, AUTO_SYNC, true)
    fun hideOverlayInApp(ctx: Context) = get(ctx, HIDE_OVERLAY_IN_APP, false)
    fun compactMode(ctx: Context) = get(ctx, COMPACT_MODE, false)

    /** Floating panel opacity, 70%–100% (default fully opaque). */
    fun overlayOpacity(ctx: Context): Float =
        try {
            sp(ctx).getFloat(OVERLAY_OPACITY, 1.0f)
        } catch (e: ClassCastException) {
            1.0f
        }.coerceIn(0.7f, 1.0f)

    fun setOverlayOpacity(ctx: Context, value: Float) {
        sp(ctx).edit().putFloat(OVERLAY_OPACITY, value.coerceIn(0.7f, 1.0f)).apply()
    }

    const val PENDING_UPDATE_VERSION = "pending_update_version"
    const val PENDING_UPDATE_URL = "pending_update_url"
    const val PENDING_UPDATE_DIGEST = "pending_update_digest"

    const val FAVORITES = "favorites"
    const val RECENT_COMPS = "recent_comps"

    /** Favorite comp slugs (unordered; display order follows the tier list). */
    private val SLUG_RE = Regex("[A-Za-z0-9_-]+")

    fun favorites(ctx: Context): Set<String> = try {
        sp(ctx).getString(FAVORITES, null)
            ?.split(',')?.filter { SLUG_RE.matches(it) }?.toSet() ?: emptySet()
    } catch (e: ClassCastException) {
        emptySet()
    }

    fun toggleFavorite(ctx: Context, slug: String): Set<String> {
        if (!SLUG_RE.matches(slug)) return favorites(ctx)
        val cur = favorites(ctx).toMutableSet()
        if (!cur.add(slug)) cur.remove(slug)
        sp(ctx).edit().putString(FAVORITES, cur.joinToString(",")).apply()
        return cur
    }

    /** Recently opened comp slugs, most recent first, capped at 2. */
    fun recents(ctx: Context): List<String> = try {
        sp(ctx).getString(RECENT_COMPS, null)
            ?.split(',')?.filter { SLUG_RE.matches(it) }?.take(2) ?: emptyList()
    } catch (e: ClassCastException) {
        emptyList()
    }

    fun recordRecent(ctx: Context, slug: String): List<String> {
        if (!SLUG_RE.matches(slug)) return recents(ctx)
        val next = (listOf(slug) + recents(ctx).filter { it != slug }).take(2)
        sp(ctx).edit().putString(RECENT_COMPS, next.joinToString(",")).apply()
        return next
    }

    const val SHOW_FAVORITES = "show_favorites"
    const val SHOW_RECENTS = "show_recents"

    /** Whether the pinned Favorites section shows at the list top. */
    fun showFavorites(ctx: Context) = get(ctx, SHOW_FAVORITES, true)

    /** Whether the pinned Recent section shows at the list top. */
    fun showRecents(ctx: Context) = get(ctx, SHOW_RECENTS, true)

    const val THEME_MODE = "theme_mode"
    const val THEME_DARK = "dark"
    const val THEME_LIGHT = "light"
    const val THEME_SYSTEM = "system"

    /** App theme: "dark" (default), "light", or "system" (follow OS). */
    fun themeMode(ctx: Context): String = try {
        when (val v = sp(ctx).getString(THEME_MODE, THEME_DARK)) {
            THEME_DARK, THEME_LIGHT, THEME_SYSTEM -> v
            else -> THEME_DARK
        }
    } catch (e: ClassCastException) {
        THEME_DARK
    }

    fun setThemeMode(ctx: Context, mode: String) {
        sp(ctx).edit().putString(THEME_MODE, mode).apply()
    }
}
