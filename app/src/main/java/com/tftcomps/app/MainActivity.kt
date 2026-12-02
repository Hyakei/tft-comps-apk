package com.tftcomps.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

/**
 * Monet (Material You) palette for the page, as CSS variables, read from
 * Android 12+'s wallpaper-derived system colors. Returns "" before API 31
 * (and on any failure), in which case the page keeps its built-in
 * Material palette. Tier colors are not part of this — they never change.
 */
internal fun monetJson(ctx: Context): String {
    if (Build.VERSION.SDK_INT < 31) return ""
    fun col(id: Int): String {
        val c = ctx.resources.getColor(id, ctx.theme)
        return String.format("#%06X", 0xFFFFFF and c)
    }
    return try {
        "{\"--bg\":\"${col(android.R.color.system_neutral1_950)}\"," +
            "\"--card\":\"${col(android.R.color.system_neutral1_900)}\"," +
            "\"--card2\":\"${col(android.R.color.system_neutral1_800)}\"," +
            "\"--pcont\":\"${col(android.R.color.system_accent1_700)}\"," +
            "\"--onpcont\":\"${col(android.R.color.system_accent1_100)}\"," +
            "\"--primary\":\"${col(android.R.color.system_accent1_200)}\"}"
    } catch (e: Exception) {
        ""
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        setContentView(webView)

        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true

        webView.webViewClient = object : WebViewClient() {
            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                // External links (TFT Academy guides) open in the browser,
                // everything else (the bundled app) stays in the WebView.
                if (url.startsWith("file:")) {
                    return false
                }
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                return true
            }
        }

        webView.addJavascriptInterface(object {
            @JavascriptInterface
            fun toggleOverlay() {
                runOnUiThread { toggleOverlayUi() }
            }

            @JavascriptInterface
            fun getMonet(): String = monetJson(this@MainActivity)

            @JavascriptInterface
            fun copyCode(text: String) {
                runOnUiThread {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("team code", text))
                    Toast.makeText(this@MainActivity, "Team code copied", Toast.LENGTH_SHORT).show()
                }
            }
        }, "AndroidBridge")

        // Modern back handling: if a comp guide (the modal dialog) is open,
        // the back gesture closes the guide and returns to the list instead
        // of closing the app.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    "(function(){var d=document.getElementById('d');if(d&&d.open){d.close();return 1;}return 0;})()"
                ) { value ->
                    if (value == "1") {
                        return@evaluateJavascript // guide closed, stay in the app
                    }
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        finish()
                    }
                }
            }
        })

        webView.loadUrl("file:///android_asset/index.html")
    }

    /** Starts the floating overlay, or sends the user to grant the permission first. */
    private fun toggleOverlayUi() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(
                this,
                "Allow 'Display over other apps' for TFT Comps, then tap Floating mode again",
                Toast.LENGTH_LONG
            ).show()
            val i = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(i)
            return
        }
        val svc = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(svc)
        } else {
            startService(svc)
        }
        Toast.makeText(
            this,
            "Floating mode on — look for the app icon bubble on your screen",
            Toast.LENGTH_LONG
        ).show()
    }
}
