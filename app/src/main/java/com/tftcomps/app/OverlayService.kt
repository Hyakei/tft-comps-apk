package com.tftcomps.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Floating overlay: a draggable bubble that opens the comp guide
 * (the same bundled index.html) in a window drawn over other apps,
 * e.g. over the TFT game. Requires the "Display over other apps"
 * permission (SYSTEM_ALERT_WINDOW), granted by the user in Settings.
 */
class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: ImageView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panel: LinearLayout? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelShown = false
    private var handle: LinearLayout? = null
    private var webView: WebView? = null
    private var bubbleAttached = false
    private var miniActive = false
    private var curMode = "list"

    // Sizes the panel window for the page's current mode. List and guide
    // share a compact corner-panel footprint (LoLCHESS-style) in
    // landscape; the mini bar is a slim strip.
    private fun applyMode(mode: String) {
        curMode = mode
        miniActive = mode == "mini"
        handle?.visibility = if (miniActive) View.GONE else View.VISIBLE
        val pp = panelParams ?: return
        val dm: DisplayMetrics = resources.displayMetrics
        val land = dm.widthPixels > dm.heightPixels
        if (miniActive) {
            pp.width = (dm.widthPixels * (if (land) 0.52 else 0.80)).toInt()
            pp.height = dp(100)
        } else {
            // "list" and "guide" share the same compact footprint — the
            // user asked for the expanded guide to match the list panel's
            // size (their screenshot of the list) instead of the old,
            // much wider 86% x 60%.
            pp.width = (dm.widthPixels * (if (land) 0.46 else 0.88)).toInt()
            pp.height = (dm.heightPixels * (if (land) 0.82 else 0.62)).toInt()
        }
        val p = panel
        if (panelShown && p != null) {
            wm.updateViewLayout(p, pp)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        val p = panel
        if (panelShown && p != null) {
            wm.removeView(p)
            panelShown = false
        }
        val b = bubble
        if (b != null && bubbleAttached) {
            wm.removeView(b)
            bubbleAttached = false
            bubble = null
        }
        super.onDestroy()
    }

    private fun startAsForeground() {
        val channelId = "overlay"
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(
                channelId, "Floating mode", NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(ch)
        }
        val open = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val n = builder
            .setContentTitle("TFT Comps floating mode")
            .setContentText("Tap the bubble to open your comp guide over the game.")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pi)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(7, n)
        }
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showBubble() {
        val b = ImageView(this)
        bubble = b
        b.setImageResource(R.mipmap.ic_launcher_foreground)
        // Show what the launcher shows: the adaptive foreground's centre
        // (the launcher mask area is the middle 72 of the 108 canvas, so a
        // 1.5x zoom), centred on the bubble and clipped to a circle. The
        // matrix must translate as well as scale — scaling about the view
        // centre alone leaves the drawable anchored to the top-left, which
        // framed the bubble on the character's hair instead of her face.
        b.scaleType = ImageView.ScaleType.MATRIX
        b.post {
            val d = b.drawable ?: return@post
            val dw = d.intrinsicWidth.toFloat()
            val dh = d.intrinsicHeight.toFloat()
            val vw = b.width.toFloat()
            val vh = b.height.toFloat()
            if (dw <= 0 || dh <= 0 || vw <= 0 || vh <= 0) return@post
            val s = max(vw / dw, vh / dh) * 1.5f
            val m = Matrix()
            m.setScale(s, s)
            m.postTranslate((vw - dw * s) / 2f, (vh - dh * s) / 2f)
            b.imageMatrix = m
        }
        b.clipToOutline = true
        b.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        val size = dp(54)
        val bp = WindowManager.LayoutParams(
            size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        bubbleParams = bp
        bp.gravity = Gravity.TOP or Gravity.START
        bp.x = dp(12)
        bp.y = dp(160)
        b.setOnTouchListener(DragTouch(bp, b, Runnable { togglePanel() }))
        wm.addView(b, bp)
        bubbleAttached = true
    }

    private fun togglePanel() {
        if (panelShown) hidePanel() else showPanel()
    }

    private fun showPanel() {
        if (panel == null) {
            buildPanel()
        }
        if (!panelShown) {
            applyMode(curMode)
            // The bubble must not overlap the panel (it used to cover the
            // mini bar's badge and first hex); it comes back on collapse.
            val b = bubble
            if (b != null && bubbleAttached) {
                wm.removeView(b)
                bubbleAttached = false
            }
            val p = panel ?: return
            wm.addView(p, panelParams)
            panelShown = true
        }
    }

    private fun hidePanel() {
        if (panelShown) {
            if (miniActive) {
                webView?.evaluateJavascript("hideMini()", null)
            }
            val p = panel ?: return
            wm.removeView(p)
            panelShown = false
            val b = bubble
            if (b != null && !bubbleAttached) {
                wm.addView(b, bubbleParams)
                bubbleAttached = true
            }
        }
    }

    private fun handleButton(text: String): TextView {
        val v = TextView(this)
        v.text = text
        v.setTextColor(0xFFC6CCDC.toInt())
        v.textSize = 13f
        v.gravity = Gravity.CENTER
        v.layoutParams = LinearLayout.LayoutParams(dp(38), dp(26))
        return v
    }

    // In mini mode the window drags NATIVELY from the mini bar's grip
    // zone (left part of the title row): the old JS-bridge drag lagged
    // and stuttered behind the finger. Drags are intercepted once they
    // pass a small slop, so taps and the bar's buttons still work.
    private inner class PanelLayout : LinearLayout(this@OverlayService) {
        private var dragStartX = 0f
        private var dragStartY = 0f
        private var dragWinX = 0
        private var dragWinY = 0
        private var dragCandidate = false
        private var dragging = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (!miniActive) {
                return super.onInterceptTouchEvent(ev)
            }
            return when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragCandidate = ev.x < width * 0.32f && ev.y < dp(52)
                    dragging = false
                    dragStartX = ev.rawX
                    dragStartY = ev.rawY
                    val pp = panelParams
                    if (pp != null) {
                        dragWinX = pp.x
                        dragWinY = pp.y
                    }
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragCandidate && !dragging &&
                        (abs(ev.rawX - dragStartX) > dp(6) || abs(ev.rawY - dragStartY) > dp(6))
                    ) {
                        dragging = true
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (dragging) {
                val pp = panelParams
                when (ev.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        if (pp != null) {
                            pp.x = dragWinX + (ev.rawX - dragStartX).roundToInt()
                            pp.y = dragWinY + (ev.rawY - dragStartY).roundToInt()
                            if (panelShown) {
                                wm.updateViewLayout(this, pp)
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        dragging = false
                        dragCandidate = false
                        return true
                    }
                    else -> return true
                }
            }
            return super.onTouchEvent(ev)
        }
    }

    /** The page's bridge inside the overlay. */
    private inner class OverlayBridge {
        @JavascriptInterface
        fun toggleOverlay() {
            stopSelf()
        }

        @JavascriptInterface
        fun getMonet(): String = monetJson(this@OverlayService)

        @JavascriptInterface
        fun setMini(mini: Boolean) {
            Handler(Looper.getMainLooper()).post {
                if (panel == null || panelParams == null) return@post
                applyMode(if (mini) "mini" else "guide")
            }
        }

        @JavascriptInterface
        fun setMode(mode: String) {
            Handler(Looper.getMainLooper()).post {
                if (panel == null || panelParams == null) return@post
                applyMode(mode)
            }
        }

        @JavascriptInterface
        fun moveBy(dx: Int, dy: Int) {
            Handler(Looper.getMainLooper()).post {
                val pp = panelParams ?: return@post
                if (panel == null) return@post
                pp.x += dx
                pp.y += dy
                val p = panel
                if (panelShown && p != null) {
                    wm.updateViewLayout(p, pp)
                }
            }
        }

        @JavascriptInterface
        fun copyCode(text: String) {
            val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("team code", text))
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(this@OverlayService, "Team code copied", Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface
        fun collapsePanel() {
            Handler(Looper.getMainLooper()).post { hidePanel() }
        }
    }

    private fun buildPanel() {
        val p = PanelLayout()
        panel = p
        p.orientation = LinearLayout.VERTICAL
        p.setBackgroundColor(0xFF1D2026.toInt())
        // Rounded corners for the whole floating window: clip the panel
        // (handle strip + WebView) to a round-rect outline; the window is
        // translucent, so the corners show the game through them.
        p.clipToOutline = true
        p.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(16).toFloat())
            }
        }

        val h = LinearLayout(this)
        handle = h
        h.orientation = LinearLayout.HORIZONTAL
        h.setBackgroundColor(0xEB262B33.toInt())
        h.gravity = Gravity.CENTER_VERTICAL

        // Ultra-minimal strip: just a grip hint on the left, collapse and
        // close on the right. The whole strip is the drag target.
        val title = TextView(this)
        title.text = "  ⠿"
        title.setTextColor(0xFF8B93A7.toInt())
        title.textSize = 12f
        title.layoutParams = LinearLayout.LayoutParams(0, dp(26), 1f)

        val collapse = handleButton("—")
        collapse.setOnClickListener { hidePanel() }
        val stop = handleButton("✕")
        stop.setOnClickListener { stopSelf() }

        h.addView(title)
        h.addView(collapse)
        h.addView(stop)
        p.addView(h)

        val web = WebView(this)
        webView = web
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        web.webViewClient = object : WebViewClient() {
            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                if (url.startsWith("file:")) {
                    return false
                }
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(i)
                return true
            }
        }
        // Inside the overlay, the page's Floating mode button stops the overlay.
        web.addJavascriptInterface(OverlayBridge(), "AndroidBridge")
        web.loadUrl("file:///android_asset/index.html?overlay=1")
        p.addView(
            web, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )

        val dm0: DisplayMetrics = resources.displayMetrics
        val land0 = dm0.widthPixels > dm0.heightPixels
        val w = (dm0.widthPixels * (if (land0) 0.46 else 0.88)).toInt()
        val hh = (dm0.heightPixels * (if (land0) 0.82 else 0.62)).toInt()
        // FLAG_NOT_TOUCH_MODAL is essential: without it the overlay is
        // touch-modal and swallows every touch outside its bounds, so the
        // game underneath can't be played while the float is open.
        val pp = WindowManager.LayoutParams(
            w, hh, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        panelParams = pp
        pp.gravity = Gravity.TOP or Gravity.START
        pp.x = dp(10)
        pp.y = dp(90)
        h.setOnTouchListener(DragTouch(pp, p, null))
    }

    /** Drags a window by its LayoutParams; a small quick touch counts as a tap. */
    private inner class DragTouch(
        private val params: WindowManager.LayoutParams,
        private val view: View,
        private val onTap: Runnable?
    ) : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var downX = 0f
        private var downY = 0f
        private var downT = 0L

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            return when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = e.rawX
                    downY = e.rawY
                    downT = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - downX).toInt()
                    params.y = startY + (e.rawY - downY).toInt()
                    wm.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (onTap != null &&
                        abs(e.rawX - downX) < dp(8) &&
                        abs(e.rawY - downY) < dp(8) &&
                        System.currentTimeMillis() - downT < 350
                    ) {
                        onTap.run()
                    }
                    true
                }
                else -> false
            }
        }
    }
}
