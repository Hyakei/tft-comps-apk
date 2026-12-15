package com.tftcomps.app.data

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Shared load shell behind every dataset repo (comps, stats,
 * augments, LBB): disk cache first, bundled asset as last-resort
 * fallback, conditional refresh via [RemoteCache]. Each repo
 * keeps its own public object and accept gate; only the identical
 * plumbing lives here.
 *
 * [memoryPeek]/[onLoaded] exist for LbbRepo's in-memory copy:
 * loadCached returns the memory copy without disk I/O when
 * present, and every successful load/refresh reports back so the
 * repo can update (or, for the bundled fallback, only seed) that
 * copy. Repos without a memory copy pass neither.
 */
internal class JsonRepo<T>(
    private val url: String,
    private val cacheName: String,
    private val etagName: String,
    private val bundledAsset: String,
    private val logLabel: String,
    private val parse: (String) -> T,
    private val usable: (T) -> Boolean,
    private val memoryPeek: (() -> T?)? = null,
    private val onCachedLoaded: ((T) -> Unit)? = null,
    private val onBundledLoaded: ((T) -> Unit)? = null,
    private val onRefreshed: ((T) -> Unit)? = null
) {
    private fun cacheFile(ctx: Context) = File(ctx.filesDir, cacheName)

    /**
     * The last server payload that was successfully fetched, kept on
     * disk. Cache-first loading shows this instantly on launch instead
     * of flashing the (possibly stale) bundled asset before every sync.
     */
    fun loadCached(ctx: Context): T? = memoryPeek?.invoke() ?: try {
        val f = cacheFile(ctx)
        if (!f.exists()) null
        // No staleness gate here: a >24h cache is still newer
        // than the bundled asset it would fall back to, so
        // rejecting it offline showed older data than the
        // phone already had. Staleness only forces an
        // unconditional refresh (RemoteCache), not display.
        else parse(f.readText()).takeIf { usable(it) }
            ?.also { onCachedLoaded?.invoke(it) }
    } catch (e: Exception) {
        Log.w("TftData", "$logLabel load failed", e)
        null
    }

    /** Bundled asset — last-resort fallback only (first install, offline, no cache). */
    fun loadBundled(ctx: Context): T? = try {
        val text = ctx.assets.open(bundledAsset).bufferedReader().use { it.readText() }
        parse(text).takeIf { usable(it) }
            ?.also { onBundledLoaded?.invoke(it) }
    } catch (e: Exception) {
        Log.w("TftData", "$logLabel load failed", e)
        null
    }

    /**
     * Revalidates the server copy against the disk cache (ETag /
     * If-None-Match via [RemoteCache]). Returns [RefreshResult.Updated]
     * (and rewrites the cache) only when the payload actually changed,
     * so callers re-render solely on real changes. Call on Dispatchers.IO.
     */
    fun refresh(ctx: Context): RefreshResult<T> =
        RemoteCache.refresh(ctx, url, cacheName, etagName, parse) {
            !usable(it)
        }.also { r ->
            if (r is RefreshResult.Updated) onRefreshed?.invoke(r.data)
        }
}
