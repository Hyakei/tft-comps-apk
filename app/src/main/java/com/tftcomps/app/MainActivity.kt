package com.tftcomps.app

import android.content.ClipData
import android.content.ClipboardManager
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
