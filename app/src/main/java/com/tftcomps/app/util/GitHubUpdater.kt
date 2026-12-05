package com.tftcomps.app.util

import com.tftcomps.app.BuildConfig

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A newer release found on GitHub. */
data class UpdateInfo(val version: String, val notes: String, val apkUrl: String)

/**
 * Checks the latest GitHub Release of Hyakei/tft-comps-apk against this
 * build's versionName and, when newer, downloads its APK asset and hands
 * it to the Android package installer via FileProvider.
 *
 * Release tags must be version tags ("v2.1", "2.1", ...). Non-version tags
 * (e.g. "TFT_TESTING_37") are ignored, so they never trigger a prompt.
 */
object GitHubUpdater {
    private const val LATEST_URL =
        "https://api.github.com/repos/Hyakei/tft-comps-apk/releases/latest"

    /** Blocking network call — run on Dispatchers.IO. Null = no update. */
    fun check(): UpdateInfo? {
        return try {
            val conn = URL(LATEST_URL).openConnection() as HttpURLConnection
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "TFT-Comps-Updater")
            if (conn.responseCode != 200) return null
            val root = JSONObject(
                conn.inputStream.bufferedReader().use { it.readText() }
            )
            val version = parseVersion(root.optString("tag_name")) ?: return null
            if (!isNewer(version, BuildConfig.VERSION_NAME)) return null
            val assets = root.optJSONArray("assets") ?: return null
            var apkUrl: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url")
                    break
                }
            }
            val url = apkUrl?.takeIf { it.isNotEmpty() } ?: return null
            UpdateInfo(version, root.optString("body").trim(), url)
        } catch (e: Exception) {
            null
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

    /** Blocking download — run on Dispatchers.IO. Null on failure. */
    fun download(ctx: Context, info: UpdateInfo): File? {
        return try {
            val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "TFT-Comps-Updater")
            if (conn.responseCode != 200) return null
            val file = File(ctx.cacheDir, "tft-comps-update.apk")
            conn.inputStream.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            if (file.length() > 0) file else null
        } catch (e: Exception) {
            null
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
