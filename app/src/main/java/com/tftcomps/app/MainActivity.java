package com.tftcomps.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

public class MainActivity extends Activity {
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                // External links (TFT Academy guides) open in the browser,
                // everything else (the bundled app) stays in the WebView.
                if (url.startsWith("file:")) {
                    return false;
                }
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                return true;
            }
        });

        webView.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void toggleOverlay() {
                runOnUiThread(() -> toggleOverlayUi());
            }

            @JavascriptInterface
            public void copyCode(String text) {
                runOnUiThread(() -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("team code", text));
                    }
                    Toast.makeText(MainActivity.this, "Team code copied", Toast.LENGTH_SHORT).show();
                });
            }
        }, "AndroidBridge");

        webView.loadUrl("file:///android_asset/index.html");
    }

    /** Starts the floating overlay, or sends the user to grant the permission first. */
    private void toggleOverlayUi() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this,
                    "Allow 'Display over other apps' for TFT Comps, then tap Floating mode again",
                    Toast.LENGTH_LONG).show();
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
            return;
        }
        Intent svc = new Intent(this, OverlayService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
        Toast.makeText(this,
                "Floating mode on — look for the app icon bubble on your screen",
                Toast.LENGTH_LONG).show();
    }

    @Override
    public void onBackPressed() {
        // If a comp guide (the modal dialog) is open, the back gesture closes
        // the guide and returns to the list instead of closing the app.
        webView.evaluateJavascript(
                "(function(){var d=document.getElementById('d');if(d&&d.open){d.close();return 1;}return 0;})()",
                value -> {
                    if ("1".equals(value)) {
                        return; // guide closed, stay in the app
                    }
                    if (webView.canGoBack()) {
                        webView.goBack();
                    } else {
                        MainActivity.super.onBackPressed();
                    }
                });
    }
}
