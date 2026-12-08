package com.tftcomps.app.util

import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.util.Date

/**
 * Minimal crash reporting: an uncaught-exception handler saves the
 * stack trace (plus app/device info) to a file; on the next launch the
 * main activity offers to share it via the system share sheet or
 * dismiss it. Nothing is sent anywhere automatically.
 */
object CrashLog {
    private const val FILE_NAME = "last_crash.txt"

    @Volatile
    private var installed = false

    fun install(ctx: Context) {
        // Synchronized: MainActivity and OverlayService both install
        // on cold start; a race would chain our own handler as prev.
        synchronized(this) {
            if (installed) return
            installed = true
            val appCtx = ctx.applicationContext
            val prev = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    write(appCtx, thread, error)
                } catch (e: Exception) {
                    // Never let reporting crash the crash path.
                }
                prev?.uncaughtException(thread, error)
            }
        }
    }

    /**
     * Where the report is written: the app's external files folder
     * (Android/data/com.tftcomps.app/files/), which the user can browse
     * from a PC over USB. Falls back to internal storage if external
     * storage is unavailable.
     */
    private fun file(ctx: Context): File {
        val ext = try {
            ctx.getExternalFilesDir(null)
        } catch (e: Exception) {
            null
        }
        return if (ext != null) File(ext, FILE_NAME) else File(ctx.filesDir, FILE_NAME)
    }

    /** Every location a report may live in (external first, then the
     *  internal path used by older builds). */
    private fun allFiles(ctx: Context): List<File> {
        val list = mutableListOf<File>()
        try {
            ctx.getExternalFilesDir(null)?.let { list.add(File(it, FILE_NAME)) }
        } catch (e: Exception) {
            // ignore
        }
        list.add(File(ctx.filesDir, FILE_NAME))
        return list.distinctBy { it.absolutePath }
    }

    private fun write(ctx: Context, thread: Thread, error: Throwable) {
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        val version = try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
            "${pi.versionName} ($code)"
        } catch (e: Exception) {
            "unknown"
        }
        val text = buildString {
            append("TFT Comps crash report\n")
            append("Time: ${Date()}\n")
            append("App version: $version\n")
            append("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
            append("Thread: ${thread.name}\n\n")
            append(sw.toString())
        }
        val dest = file(ctx)
        val tmp = File(dest.parentFile, dest.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(dest)) {
            dest.writeText(text)
            tmp.delete()
        }
    }

    /** The saved crash report, if the app crashed on a previous run. */
    fun pending(ctx: Context): String? {
        for (f in allFiles(ctx)) {
            try {
                if (f.exists()) {
                    val text = f.readText()
                    if (text.isNotBlank()) return text
                }
            } catch (e: Exception) {
                // try the next location
            }
        }
        return null
    }

    fun clear(ctx: Context) {
        for (f in allFiles(ctx)) {
            try {
                f.delete()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun shareIntent(text: String): Intent =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "TFT Comps crash log")
            .putExtra(Intent.EXTRA_TEXT, text)
}
