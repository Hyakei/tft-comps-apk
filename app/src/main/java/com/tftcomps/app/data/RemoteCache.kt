package com.tftcomps.app.data

import android.content.Context
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared conditional-fetch engine behind every repo's refresh. The last
 * good payload lives in a disk cache inside filesDir; its ETag is stored
 * in a sibling file and sent back as If-None-Match so an unchanged
 * payload costs a 304 instead of a full download. The conditional
 * header is only sent when BOTH the cache and the ETag exist — a
 * missing cache always fetches fresh.
 *
 * Integrity rules (learned the hard way):
 * - Refreshes for one cache file are serialized on a per-file lock, so
 *   two callers (activity, overlay, tabs) can never interleave a cache
 *   write with an ETag write and pair a payload with the wrong ETag.
 * - Cache writes go to a temp file in the same directory and are
 *   renamed over the live cache; a crash mid-write leaves the old
 *   cache intact.
 * - The ETag is saved only after that rename succeeds. If persisting
 *   fails, the fresh data still applies for this session but the next
 *   launch refetches unconditionally instead of trusting a 304.
 * - A 304 is only trusted when the on-disk cache still exists and
 *   parses non-empty; otherwise the payload is fetched again without
 *   the conditional header.
 */
internal object RemoteCache {

    private const val TAG = "TftData"
    /** Cache entries older than this are revalidated with an
     *  unconditional fetch instead of trusting the ETag blindly. */
    private const val MAX_AGE_MS = 24L * 60 * 60 * 1000
    private const val MAX_PAYLOAD_CHARS = 8 * 1024 * 1024

    private fun fetchedAtFile(ctx: Context, cacheName: String) =
        File(ctx.filesDir, "$cacheName.fetchedat")

    /** True when the cache is missing its freshness stamp, the stamp is
     *  unreadable, or the cached payload is older than [MAX_AGE_MS]. */
    fun isStale(ctx: Context, cacheName: String): Boolean {
        val f = fetchedAtFile(ctx, cacheName)
        if (!f.exists()) return true
        val ts = try {
            f.readText().trim().toLongOrNull()
        } catch (e: Exception) {
            null
        } ?: return true
        val age = System.currentTimeMillis() - ts
        return age < 0 || age > MAX_AGE_MS
    }

    private fun touchFetchedAt(ctx: Context, cacheName: String) {
        try {
            fetchedAtFile(ctx, cacheName).writeText(System.currentTimeMillis().toString())
        } catch (e: Exception) {
            Log.w(TAG, "fetched-at stamp failed for $cacheName", e)
        }
    }

    private val locks = ConcurrentHashMap<String, Any>()
    private fun lockFor(cacheName: String): Any =
        locks.getOrPut(cacheName) { Any() }

    fun <T> refresh(
        ctx: Context,
        url: String,
        cacheName: String,
        etagName: String,
        parse: (String) -> T,
        isEmpty: (T) -> Boolean
    ): RefreshResult<T> = synchronized(lockFor(cacheName)) {
        refreshLocked(ctx, url, cacheName, etagName, parse, isEmpty)
    }

    /** Delete one cache+ETag pair under the same lock refresh uses, so a
     *  clear can never race an in-flight refresh for that dataset. */
    fun clear(ctx: Context, cacheName: String, etagName: String) {
        synchronized(lockFor(cacheName)) {
            File(ctx.filesDir, cacheName).delete()
            File(ctx.filesDir, etagName).delete()
            fetchedAtFile(ctx, cacheName).delete()
        }
    }

    private sealed interface Attempt<out T> {
        data object NotModified : Attempt<Nothing>
        data object Failed : Attempt<Nothing>
        data class Fresh<T>(val text: String, val data: T, val etag: String?) : Attempt<T>
    }

    private fun <T> refreshLocked(
        ctx: Context,
        url: String,
        cacheName: String,
        etagName: String,
        parse: (String) -> T,
        isEmpty: (T) -> Boolean
    ): RefreshResult<T> {
        val cache = File(ctx.filesDir, cacheName)
        val etagFile = File(ctx.filesDir, etagName)
        // A stale entry (older than MAX_AGE_MS, or unstamped from an
        // older app version) is fetched unconditionally once, so an
        // app update can never strand the UI on a pre-update cache.
        val stale = isStale(ctx, cacheName)
        var attempt = 0
        while (true) {
            attempt++
            when (val r = attemptOnce(
                url, cache, etagFile, parse, isEmpty,
                sendEtag = attempt == 1 && !stale
            )) {
                is Attempt.Fresh -> {
                    val old = try {
                        if (cache.exists()) cache.readText() else null
                    } catch (e: Exception) {
                        null
                    }
                    if (old == r.text) {
                        // Byte-identical: keep the UI, but still store
                        // the fresh ETag so revalidation stays anchored.
                        // (The cache file provably exists and matches.)
                        r.etag?.let { saveEtag(etagFile, it) }
                        touchFetchedAt(ctx, cacheName)
                        return RefreshResult.UpToDate
                    }
                    val persisted = persistAtomically(cache, r.text)
                    if (persisted) {
                        r.etag?.let { saveEtag(etagFile, it) }
                        touchFetchedAt(ctx, cacheName)
                    }
                    return RefreshResult.Updated(r.data)
                }
                Attempt.NotModified -> {
                    if (cacheUsable(cache, parse, isEmpty)) {
                        touchFetchedAt(ctx, cacheName)
                        return RefreshResult.UpToDate
                    }
                    if (attempt >= 2) return RefreshResult.Failed
                    // Cache missing/corrupt despite the 304: loop once
                    // more without the conditional header.
                }
                Attempt.Failed -> return RefreshResult.Failed
            }
        }
    }

    private fun <T> attemptOnce(
        url: String,
        cache: File,
        etagFile: File,
        parse: (String) -> T,
        isEmpty: (T) -> Boolean,
        sendEtag: Boolean
    ): Attempt<T> {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.useCaches = false
            conn.setRequestProperty("Cache-Control", "no-cache")
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            if (sendEtag && cache.exists() && etagFile.exists()) {
                val etag = try {
                    etagFile.readText().trim()
                } catch (e: Exception) {
                    ""
                }
                if (etag.isNotBlank()) {
                    conn.setRequestProperty("If-None-Match", etag)
                }
            }
            return when (conn.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> Attempt.NotModified
                HttpURLConnection.HTTP_OK -> {
                    val etag = conn.getHeaderField("ETag")
                    // Bounded read: payloads are ~600KB; an unbounded
                    // readText() on a broken/hostile response could
                    // OOM the app. Over-cap = failed attempt, old
                    // cache kept.
                    val text = conn.inputStream.bufferedReader().use { r ->
                        val sb = StringBuilder()
                        val buf = CharArray(16384)
                        while (true) {
                            val n = r.read(buf)
                            if (n < 0) break
                            sb.append(buf, 0, n)
                            if (sb.length > MAX_PAYLOAD_CHARS) {
                                Log.w(TAG, "payload over cap for $url — rejected")
                                return Attempt.Failed
                            }
                        }
                        sb.toString()
                    }
                    val d = try {
                        parse(text)
                    } catch (e: Exception) {
                        Log.w(TAG, "parse failed for $url — payload rejected, keeping old cache", e)
                        return Attempt.Failed
                    }
                    if (isEmpty(d)) {
                        Log.w(TAG, "empty payload from $url — rejected, keeping old cache")
                        Attempt.Failed
                    } else Attempt.Fresh(text, d, etag)
                }
                else -> {
                    Log.w(TAG, "HTTP ${conn.responseCode} for $url")
                    Attempt.Failed
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "fetch failed for $url", e)
            return Attempt.Failed
        } finally {
            conn?.disconnect()
        }
    }

    private fun <T> cacheUsable(
        cache: File,
        parse: (String) -> T,
        isEmpty: (T) -> Boolean
    ): Boolean = try {
        !isEmpty(parse(cache.readText()))
    } catch (e: Exception) {
        false
    }

    /** Write via a same-directory temp file + rename, so readers (and a
     *  crash) never see a truncated cache. False when persistence failed. */
    private fun persistAtomically(cache: File, text: String): Boolean {
        val tmp = File(cache.parentFile, cache.name + ".tmp." + System.nanoTime())
        return try {
            tmp.writeText(text)
            try {
                Files.move(
                    tmp.toPath(), cache.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING
                )
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), cache.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "cache persist failed for ${cache.name}", e)
            tmp.delete()
            false
        }
    }

    private fun saveEtag(etagFile: File, etag: String) {
        try {
            if (etag.isNotBlank()) etagFile.writeText(etag)
        } catch (e: Exception) {
            // ETag persistence is best-effort: without it the next
            // refresh simply fetches unconditionally.
        }
    }
}

/**
 * The one cache → bundled → refresh loading chain shared by every
 * screen (main list, overlay, stats tabs). Values already on screen
 * are never overwritten by an older source: cache only fills an empty
 * slot, bundled only if cache missed, and refresh swaps in only on a
 * real payload change. All repo calls are blocking, so each runs on
 * Dispatchers.IO here.
 */
internal suspend fun <T> loadChain(
    current: () -> T?,
    setValue: (T) -> Unit,
    loadCached: () -> T?,
    loadBundled: () -> T?,
    refresh: () -> RefreshResult<T>,
    autoSync: Boolean
) {
    if (current() == null) {
        withContext(Dispatchers.IO) { loadCached() }?.let(setValue)
    }
    if (current() == null) {
        withContext(Dispatchers.IO) { loadBundled() }?.let(setValue)
    }
    if (autoSync) {
        val r = withContext(Dispatchers.IO) { refresh() }
        if (r is RefreshResult.Updated) setValue(r.data)
    }
}
