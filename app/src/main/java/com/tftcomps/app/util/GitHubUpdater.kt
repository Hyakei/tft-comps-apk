package com.tftcomps.app.util

import com.tftcomps.app.BuildConfig

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** A newer release found on GitHub. [digest] is the release asset's
 *  sha256 digest as reported by the API ("sha256:…"), when present. */
data class UpdateInfo(val version: String, val notes: String, val apkUrl: String, val digest: String? = null)

/**
 * Checks the latest GitHub Release of Hyakei/tft-comps-apk against this
 * build's versionName and, when newer, downloads its APK asset and hands
 * it to the Android package installer via FileProvider.
 *
 * Release tags must be version tags ("v2.1", "2.1", ...). Non-version tags
 * (e.g. "TFT_TESTING_37") are ignored, so they never trigger a prompt.
 */
object GitHubUpdater {
    private const val TAG = "TftUpdater"
    private const val LATEST_URL =
        "https://api.github.com/repos/Hyakei/tft-comps-apk/releases/latest"
    /** Release APKs are ~12 MB; anything past this is not our update. */
    private const val MAX_APK_BYTES = 64L * 1024 * 1024

    /** Outcome of a manual update check, so the UI can tell "you are
     *  current" apart from "the check itself failed" (rate-limit,
     *  offline, HTTP error) instead of claiming latest-version. */
    sealed interface CheckStatus {
        data class Found(val info: UpdateInfo) : CheckStatus
        data object Latest : CheckStatus
        data class Failed(val reason: String) : CheckStatus
    }

    /** Blocking network call — run on Dispatchers.IO. Null = no prompt
     *  (up to date, check failed, or no usable asset). */
    fun check(): UpdateInfo? =
        (checkStatus() as? CheckStatus.Found)?.info

    /** Full-result variant for the Settings "Check for updates" action. */
    fun checkStatus(): CheckStatus {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(LATEST_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "TFT-Comps-Updater")
            if (conn.responseCode != 200) {
                return CheckStatus.Failed("HTTP ${conn.responseCode}")
            }
            // Bounded read (release JSON is a few KB): never let a
            // broken response stream unbounded into memory.
            val body = conn.inputStream.bufferedReader().use { r ->
                val sb = StringBuilder()
                val buf = CharArray(16384)
                while (true) {
                    val n = r.read(buf)
                    if (n < 0) break
                    sb.append(buf, 0, n)
                    if (sb.length > 1024 * 1024) {
                        return CheckStatus.Failed("release response too large")
                    }
                }
                sb.toString()
            }
            val root = JSONObject(body)
            val version = parseVersion(root.optString("tag_name"))
                ?: return CheckStatus.Failed("unrecognized release tag")
            if (!isNewer(version, BuildConfig.VERSION_NAME)) {
                return CheckStatus.Latest
            }
            val assets = root.optJSONArray("assets")
                ?: return CheckStatus.Failed("release has no assets")
            var apkUrl: String? = null
            var digest: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                if (!asset.optString("name").endsWith(".apk", ignoreCase = true)) continue
                val url = asset.optString("browser_download_url")
                // Only ever follow the canonical download host; a forged
                // or drifted asset URL must not steer the download.
                if (!url.startsWith("https://github.com/")) continue
                apkUrl = url
                digest = asset.optString("digest").ifBlank { null }
                break
            }
            val url = apkUrl
                ?: return CheckStatus.Failed("no APK asset in latest release")
            CheckStatus.Found(UpdateInfo(version, root.optString("body").trim(), url, digest))
        } catch (e: Exception) {
            Log.w(TAG, "update check failed", e)
            CheckStatus.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    /** "v2.1" / "2.1.3" -> the bare version; anything else -> null. */
    private fun parseVersion(tag: String): String? {
        val t = tag.trim().removePrefix("v").removePrefix("V")
        return if (t.matches(Regex("""\d+(\.\d+)*"""))) t else null
    }

    private fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.split(".").map { it.toIntOrNull() ?: 0 }
        val b = current.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** True when this app may install packages (always true before API 26). */
    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    /** Settings page where the user allows installs from this app. */
    fun unknownSourcesIntent(ctx: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:" + ctx.packageName)
        )

    /** Blocking download — run on Dispatchers.IO. Writes to a unique
     *  temp file (concurrent downloads can't interleave), enforces a
     *  size cap, verifies the asset sha256 digest when the API
     *  reported one, then renames into place. Null on any failure. */
    fun download(ctx: Context, info: UpdateInfo): File? {
        if (!info.apkUrl.startsWith("https://github.com/")) return null
        var conn: HttpURLConnection? = null
        val tmp = File(ctx.cacheDir, "tft-comps-update-" + System.nanoTime() + ".tmp")
        val dest = File(ctx.cacheDir, "tft-comps-update.apk")
        try {
            conn = URL(info.apkUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            if (conn.responseCode != 200) {
                Log.w(TAG, "APK download HTTP ${conn.responseCode}")
                return null
            }
            if (conn.contentLengthLong > MAX_APK_BYTES) {
                Log.w(TAG, "APK too large: ${conn.contentLengthLong} bytes")
                return null
            }
            val hasher = MessageDigest.getInstance("SHA-256")
            var total = 0L
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_APK_BYTES) {
                            Log.w(TAG, "APK download exceeded size cap")
                            tmp.delete()
                            return null
                        }
                        hasher.update(buf, 0, n)
                        output.write(buf, 0, n)
                    }
                }
            }
            if (total == 0L) return null
            val expected = info.digest?.removePrefix("sha256:")?.lowercase()
            if (!expected.isNullOrEmpty()) {
                val actual = hasher.digest().joinToString("") { "%02x".format(it) }
                if (actual != expected) {
                    Log.w(TAG, "APK digest mismatch (expected $expected, got $actual)")
                    tmp.delete()
                    return null
                }
            }
            try {
                Files.move(tmp.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                if (!tmp.renameTo(dest)) {
                    tmp.delete()
                    return null
                }
            }
            return dest.takeIf { it.length() > 0 }
        } catch (e: Exception) {
            Log.w(TAG, "APK download failed", e)
            tmp.delete()
            return null
        } finally {
            conn?.disconnect()
        }
    }

    /** Opens the Android package installer for a downloaded APK. */
    fun install(ctx: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            ctx, ctx.packageName + ".fileprovider", file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
    }
}
