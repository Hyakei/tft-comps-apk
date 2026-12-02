package com.tftcomps.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Floating overlay: a draggable bubble that opens the comp guide
 * (the same bundled index.html) in a window drawn over other apps,
 * e.g. over the TFT game. Requires the "Display over other apps"
 * permission (SYSTEM_ALERT_WINDOW), granted by the user in Settings.
 */
public class OverlayService extends Service {
    private WindowManager wm;
    private ImageView bubble;
    private WindowManager.LayoutParams bubbleParams;
    private LinearLayout panel;
    private WindowManager.LayoutParams panelParams;
    private boolean panelShown = false;
    private LinearLayout handle;
    private WebView webView;
    private boolean bubbleAttached = false;
    private boolean miniActive = false;
    private String curMode = "list";

    // Sizes the panel window for the page's current mode. List and guide
    // share a compact corner-panel footprint (LoLCHESS-style) in
    // landscape; the mini bar is a slim strip.
    private void applyMode(String mode) {
        curMode = mode;
        miniActive = "mini".equals(mode);
        if (handle != null) {
            handle.setVisibility(miniActive ? View.GONE : View.VISIBLE);
        }
        if (panelParams == null) {
            return;
        }
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean land = dm.widthPixels > dm.heightPixels;
        if (miniActive) {
            panelParams.width = (int) (dm.widthPixels * (land ? 0.52 : 0.80));
            panelParams.height = dp(100);
        } else {
            // "list" and "guide" share the same compact footprint — the
            // user asked for the expanded guide to match the list panel's
            // size (their screenshot of the list) instead of the old,
            // much wider 86% x 60%.
            panelParams.width = (int) (dm.widthPixels * (land ? 0.46 : 0.88));
            panelParams.height = (int) (dm.heightPixels * (land ? 0.82 : 0.62));
        }
        if (panelShown && panel != null) {
            wm.updateViewLayout(panel, panelParams);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startAsForeground();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        showBubble();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (panelShown && panel != null) {
            wm.removeView(panel);
            panelShown = false;
        }
        if (bubble != null && bubbleAttached) {
            wm.removeView(bubble);
            bubbleAttached = false;
            bubble = null;
        }
        super.onDestroy();
    }

    private void startAsForeground() {
        String channelId = "overlay";
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    channelId, "Floating mode", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(ch);
            }
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, channelId)
                : new Notification.Builder(this);
        Notification n = builder
                .setContentTitle("TFT Comps floating mode")
                .setContentText("Tap the bubble to open your comp guide over the game.")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(7, n);
        }
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private void showBubble() {
        bubble = new ImageView(this);
        bubble.setImageResource(R.mipmap.ic_launcher_foreground);
        // Show what the launcher shows: the adaptive foreground's centre
        // (the launcher mask area is the middle 72 of the 108 canvas, so a
        // 1.5x zoom), centred on the bubble and clipped to a circle. The
        // matrix must translate as well as scale — scaling about the view
        // centre alone leaves the drawable anchored to the top-left, which
        // framed the bubble on the character's hair instead of her face.
        bubble.setScaleType(ImageView.ScaleType.MATRIX);
        bubble.post(() -> {
            if (bubble.getDrawable() == null) return;
            float dw = bubble.getDrawable().getIntrinsicWidth();
            float dh = bubble.getDrawable().getIntrinsicHeight();
            float vw = bubble.getWidth(), vh = bubble.getHeight();
            if (dw <= 0 || dh <= 0 || vw <= 0 || vh <= 0) return;
            float s = Math.max(vw / dw, vh / dh) * 1.5f;
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(s, s);
            m.postTranslate((vw - dw * s) / 2f, (vh - dh * s) / 2f);
            bubble.setImageMatrix(m);
        });
        bubble.setClipToOutline(true);
        bubble.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        int size = dp(54);
        bubbleParams = new WindowManager.LayoutParams(
                size, size, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = dp(12);
        bubbleParams.y = dp(160);
        bubble.setOnTouchListener(new DragTouch(bubbleParams, bubble, this::togglePanel));
        wm.addView(bubble, bubbleParams);
        bubbleAttached = true;
    }

    private void togglePanel() {
        if (panelShown) {
            hidePanel();
        } else {
            showPanel();
        }
    }

    private void showPanel() {
        if (panel == null) {
            buildPanel();
        }
        if (!panelShown) {
            applyMode(curMode);
            // The bubble must not overlap the panel (it used to cover the
            // mini bar's badge and first hex); it comes back on collapse.
            if (bubble != null && bubbleAttached) {
                wm.removeView(bubble);
                bubbleAttached = false;
            }
            wm.addView(panel, panelParams);
            panelShown = true;
        }
    }

    private void hidePanel() {
        if (panelShown) {
            if (miniActive && webView != null) {
                webView.evaluateJavascript("hideMini()", null);
            }
            wm.removeView(panel);
            panelShown = false;
            if (bubble != null && !bubbleAttached) {
                wm.addView(bubble, bubbleParams);
                bubbleAttached = true;
            }
        }
    }

    private TextView handleButton(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextColor(0xFFC6CCDC);
        v.setTextSize(13);
        v.setGravity(Gravity.CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(38), dp(26)));
        return v;
    }

    private void buildPanel() {
        // In mini mode the window drags NATIVELY from the mini bar's grip
        // zone (left part of the title row): the old JS-bridge drag lagged
        // and stuttered behind the finger. Drags are intercepted once they
        // pass a small slop, so taps and the bar's buttons still work.
        panel = new LinearLayout(this) {
            private float dragStartX, dragStartY;
            private int dragWinX, dragWinY;
            private boolean dragCandidate, dragging;

            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (!miniActive) {
                    return super.onInterceptTouchEvent(ev);
                }
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dragCandidate = ev.getX() < getWidth() * 0.32f && ev.getY() < dp(52);
                        dragging = false;
                        dragStartX = ev.getRawX();
                        dragStartY = ev.getRawY();
                        if (panelParams != null) {
                            dragWinX = panelParams.x;
                            dragWinY = panelParams.y;
                        }
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (dragCandidate && !dragging
                                && (Math.abs(ev.getRawX() - dragStartX) > dp(6)
                                || Math.abs(ev.getRawY() - dragStartY) > dp(6))) {
                            dragging = true;
                            return true;
                        }
                        return false;
                    default:
                        return false;
                }
            }

            @Override
            public boolean onTouchEvent(MotionEvent ev) {
                if (dragging) {
                    switch (ev.getActionMasked()) {
                        case MotionEvent.ACTION_MOVE:
                            panelParams.x = dragWinX + Math.round(ev.getRawX() - dragStartX);
                            panelParams.y = dragWinY + Math.round(ev.getRawY() - dragStartY);
                            if (panelShown) {
                                wm.updateViewLayout(this, panelParams);
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            dragging = false;
                            dragCandidate = false;
                            return true;
                        default:
                            return true;
                    }
                }
                return super.onTouchEvent(ev);
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xFF14161D);
        // Rounded corners for the whole floating window: clip the panel
        // (handle strip + WebView) to a round-rect outline; the window is
        // translucent, so the corners show the game through them.
        panel.setClipToOutline(true);
        panel.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
            }
        });

        handle = new LinearLayout(this);
        handle.setOrientation(LinearLayout.HORIZONTAL);
        handle.setBackgroundColor(0xEB222839);
        handle.setGravity(Gravity.CENTER_VERTICAL);

        // Ultra-minimal strip: just a grip hint on the left, collapse and
        // close on the right. The whole strip is the drag target.
        TextView title = new TextView(this);
        title.setText("  ⠿");
        title.setTextColor(0xFF8B93A7);
        title.setTextSize(12);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, dp(26), 1f));

        TextView collapse = handleButton("—");
        collapse.setOnClickListener(v -> hidePanel());
        TextView stop = handleButton("✕");
        stop.setOnClickListener(v -> stopSelf());

        handle.addView(title);
        handle.addView(collapse);
        handle.addView(stop);
        panel.addView(handle);

        WebView web = new WebView(this);
        webView = web;
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url.startsWith("file:")) {
                    return false;
                }
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return true;
            }
        });
        // Inside the overlay, the page's Floating mode button stops the overlay.
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void toggleOverlay() {
                stopSelf();
            }

            @JavascriptInterface
            public void setMini(boolean mini) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (panel == null || panelParams == null) {
                        return;
                    }
                    applyMode(mini ? "mini" : "guide");
                });
            }

            @JavascriptInterface
            public void setMode(String mode) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (panel == null || panelParams == null) {
                        return;
                    }
                    applyMode(mode);
                });
            }

            @JavascriptInterface
            public void moveBy(int dx, int dy) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    if (panel == null || panelParams == null) {
                        return;
                    }
                    panelParams.x += dx;
                    panelParams.y += dy;
                    if (panelShown) {
                        wm.updateViewLayout(panel, panelParams);
                    }
                });
            }

            @JavascriptInterface
            public void copyCode(String text) {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("team code", text));
                }
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                        Toast.makeText(OverlayService.this, "Team code copied", Toast.LENGTH_SHORT).show());
            }

            @JavascriptInterface
            public void collapsePanel() {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> hidePanel());
            }
        }, "AndroidBridge");
        web.loadUrl("file:///android_asset/index.html?overlay=1");
        panel.addView(web, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        android.util.DisplayMetrics dm0 = getResources().getDisplayMetrics();
        boolean land0 = dm0.widthPixels > dm0.heightPixels;
        int w = (int) (dm0.widthPixels * (land0 ? 0.46 : 0.88));
        int h = (int) (dm0.heightPixels * (land0 ? 0.82 : 0.62));
        // FLAG_NOT_TOUCH_MODAL is essential: without it the overlay is
        // touch-modal and swallows every touch outside its bounds, so the
        // game underneath can't be played while the float is open.
        panelParams = new WindowManager.LayoutParams(
                w, h, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;
        panelParams.x = dp(10);
        panelParams.y = dp(90);
        handle.setOnTouchListener(new DragTouch(panelParams, panel, null));
    }

    /** Drags a window by its LayoutParams; a small quick touch counts as a tap. */
    private class DragTouch implements View.OnTouchListener {
        private final WindowManager.LayoutParams params;
        private final View view;
        private final Runnable onTap;
        private int startX;
        private int startY;
        private float downX;
        private float downY;
        private long downT;

        DragTouch(WindowManager.LayoutParams p, View v, Runnable r) {
            params = p;
            view = v;
            onTap = r;
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = params.x;
                    startY = params.y;
                    downX = e.getRawX();
                    downY = e.getRawY();
                    downT = System.currentTimeMillis();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    params.x = startX + (int) (e.getRawX() - downX);
                    params.y = startY + (int) (e.getRawY() - downY);
                    wm.updateViewLayout(view, params);
                    return true;
                case MotionEvent.ACTION_UP:
                    if (onTap != null
                            && Math.abs(e.getRawX() - downX) < dp(8)
                            && Math.abs(e.getRawY() - downY) < dp(8)
                            && System.currentTimeMillis() - downT < 350) {
                        onTap.run();
                    }
                    return true;
                default:
                    return false;
            }
        }
    }
}
