package com.tftcomps.app.data

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Shared conditional-fetch engine behind DataRepo.refresh and
 * StatsRepo.refresh. The last good payload is kept in a disk cache
 * inside filesDir; its ETag is stored in a sibling file and sent back
 * as If-None-Match so an unchanged payload costs a 304 instead of a
 * full download. The conditional header is only sent when BOTH the
 * cache and the ETag exist — a missing cache always fetches fresh.
 */
internal object RemoteCache {

    fun <T> refresh(
        ctx: Context,
        url: String,
        cacheName: String,
        etagName: String,
        parse: (String) -> T,
        isEmpty: (T) -> Boolean
    ): RefreshResult<T> {
        val cache = File(ctx.filesDir, cacheName)
        val etagFile = File(ctx.filesDir, etagName)
        var conn: HttpURLConnection? = null
        try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.useCaches = false
            conn.setRequestProperty("Cache-Control", "no-cache")
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            if (cache.exists() && etagFile.exists()) {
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
                HttpURLConnection.HTTP_NOT_MODIFIED -> RefreshResult.UpToDate
                HttpURLConnection.HTTP_OK -> {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val d = try {
                        parse(text)
                    } catch (e: Exception) {
                        return RefreshResult.Failed
                    }
                    if (isEmpty(d)) return RefreshResult.Failed
                    val old = try {
                        if (cache.exists()) cache.readText() else null
                    } catch (e: Exception) {
                        null
                    }
                    if (old == text) {
                        // Byte-identical: keep the UI, but still store
                        // the fresh ETag so revalidation stays anchored.
                        saveEtag(conn, etagFile)
                        RefreshResult.UpToDate
                    } else {
                        try {
                            cache.writeText(text)
                        } catch (e: Exception) {
                            // Cache write is best-effort; fresh data applies.
                        }
                        saveEtag(conn, etagFile)
                        RefreshResult.Updated(d)
                    }
                }
                else -> RefreshResult.Failed
            }
        } catch (e: Exception) {
            return RefreshResult.Failed
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveEtag(conn: HttpURLConnection, etagFile: File) {
        try {
            val etag = conn.getHeaderField("ETag")
            if (!etag.isNullOrBlank()) etagFile.writeText(etag)
        } catch (e: Exception) {
            // ETag persistence is best-effort.
        }
    }
}
