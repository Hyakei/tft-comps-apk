package com.tftcomps.app.service

import com.tftcomps.app.MainActivity
import com.tftcomps.app.R
import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*
import com.tftcomps.app.ui.guide.*
import com.tftcomps.app.util.CrashLog

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Floating overlay: a slim tab on the screen edge that opens the comp
 * guide in a window drawn over other apps, e.g. over the TFT game.
 * The panel's UI is Jetpack Compose, hosted in a ComposeView inside
 * the window.
 * Requires the "Display over other apps" permission
 * (SYSTEM_ALERT_WINDOW), granted by the user in Settings.
 */

class OverlayService : Service() {

    companion object {
        /** True while the service is alive (set in onCreate/onDestroy).
         *  Same process as MainActivity, so the activity can check it
         *  before sending intents — startService on a stopped service
         *  would start it. */
        @Volatile
        var isRunning: Boolean = false

        /** Hide the edge tab (used while MainActivity is foreground). */
        const val ACTION_HIDE_TAB = "com.tftcomps.app.HIDE_TAB"

        /** Restore the edge tab hidden by ACTION_HIDE_TAB. */
        const val ACTION_SHOW_TAB = "com.tftcomps.app.SHOW_TAB"

        /** Land docked: tuck any open panel away and show the edge
         *  tab. Sent by MainActivity's float button right before the
         *  activity finishes, so the user lands on their game with
         *  the sidebar tab waiting at the edge. */
        const val ACTION_SHOW_SIDEBAR = "com.tftcomps.app.SHOW_SIDEBAR"
    }

    /** Set by ACTION_HIDE_TAB while MainActivity is in the foreground;
     *  dock() checks it so the tab doesn't reappear over the app. */
    private var appInForeground = false

    private lateinit var wm: WindowManager

    // WindowManager calls never throw out of the service: the overlay
    // permission can be revoked while the process lives (or between a
    // sticky restart and its first show), and views can already be
    // attached/detached when a second show/dock races. A failed call
    // simply means "not shown this time" — the next show retries.
    /** True only when the view is attached afterwards. Callers
     *  must store this in their shown/attached flag instead of
     *  assuming success: with the permission revoked, an assumed
     *  `tabAttached = true` made showTab() early-return forever
     *  and the float stayed silently dead until service restart. */
    private fun safeAddView(view: View, params: WindowManager.LayoutParams?): Boolean {
        if (params == null || !Settings.canDrawOverlays(this)) return false
        return try {
            wm.addView(view, params)
            true
        } catch (e: Exception) {
            // Already attached counts as shown; permission lost
            // mid-call leaves the view parentless.
            view.parent != null
        }
    }

    private fun safeRemoveView(view: View) {
        try {
            wm.removeView(view)
        } catch (e: Exception) {
            // Not attached (anymore); nothing to undo.
        }
    }

    private fun safeUpdateViewLayout(view: View, params: WindowManager.LayoutParams?) {
        if (params == null) return
        try {
            wm.updateViewLayout(view, params)
        } catch (e: Exception) {
            // View detached underneath us; next show re-attaches fresh.
        }
    }
    private var panel: LinearLayout? = null
    /** The view actually added to the WindowManager: a plain wrapper
     *  holding the panel. Compose resolves its window recomposer (and
     *  the view-tree owners) from this root view, so the owners are
     *  registered on it. */
    private var panelRoot: android.widget.FrameLayout? = null
    private var composeView: ComposeView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var panelShown = false
    private var grip: View? = null
    // The float's resting state is a slim tab on the screen edge:
    // tap it to open the panel, swipe the panel up to dock back.
    private var tab: TextView? = null
    private var tabParams: WindowManager.LayoutParams? = null
    private var tabAttached = false
    private var owners: OverlayOwners? = null

    // The MiniBar's OWN window (see buildMini): separate from the
    // panel window, so switching between them is hide-one /
    // show-the-other and neither window ever resizes. A resized
    // overlay window makes SurfaceFlinger present the stale buffer
    // of the old mode inside the new bounds — the switch ghosting
    // that the single-window design could not shake.
    private var miniRoot: MiniRootLayout? = null
    private var miniParams: WindowManager.LayoutParams? = null
    private var miniComposeView: ComposeView? = null
    private var miniShown = false

    /** MiniBar expand state: the compact guide panel merged into
     *  the bar (user decision 2026-12-13). Remembered across dock /
     *  reopen and service restarts via the "overlay" prefs
     *  (mini_expanded); the expanded window height is FIXED and
     *  the panel scrolls inside it. */
    private var miniExpanded by mutableStateOf(false)

    /** Which window the edge tab reopens: the one that was up when
     *  the float was docked. */
    private var lastWindow = "panel"

    /** True while either overlay window is attached. The intents
     *  and dock() key off this, so a window and the edge tab (or
     *  two windows) are never attached at once. */
    private val anyWindowShown: Boolean get() = panelShown || miniShown

    // Compose-observed overlay state. curMode is the PANEL's
    // content mode ("list" / "guide"); the MiniBar lives in its
    // own window and is not a panel mode anymore.
    private var curMode by mutableStateOf("list")
    private var current by mutableStateOf<Triple<String, String, String>?>(null)
    // Double Up selection, parallel to `current`: cluster id
    // (e.g. "431008"), never a guide slug, so the two namespaces
    // cannot collide. Exactly one of current/currentDuId drives
    // the MiniBar; selecting either kind clears the other.
    private var currentDuId by mutableStateOf<String?>(null)
    // Panel tab ("comps" / "doubleup") and open Double Up detail,
    // service-held like the scroll ints so dock/reopen restores
    // them; stopping the overlay resets.
    private var savedOverlayTab = "comps"
    private var savedDuDetailId: String? = null
    private var savedDuListIndex = 0
    private var savedDuListOffset = 0
    private var savedDuDetailScroll = 0
    private var savedDuDetailScrollId: String? = null

    // Scroll positions persisted OUTSIDE the composition, as plain
    // ints: if the panel's ComposeView is ever fully recreated (not
    // just detached), these seed the recreated list/guide scroll
    // states, so the tier list never resets to the top across
    // dock/reopen cycles. They are plain service fields, so they die
    // with the service — stopping the overlay (✕) is the reset.
    private var savedListIndex = 0
    private var savedListOffset = 0
    private var savedGuideScroll = 0
    private var savedGuideSlug: String? = null
    private var savedMiniScroll = 0
    private var savedMiniSlug: String? = null

    // The last loaded comp/stats payloads, held by the service so a
    // fresh ComposeView (every reopen from the edge tab) starts with
    // the data already in hand instead of flashing "Loading comps…"
    // while its LaunchedEffect reloads from disk. Null only until
    // the first load completes (genuine cold start). Snapshot state,
    // because the MiniBar window's composition reads them too.
    private var loadedData by mutableStateOf<CompData?>(null)
    private var loadedStats by mutableStateOf<StatsData?>(null)
    // Augment payloads ride along with comp/stats: without this the
    // seeded-reopen path skipped their load and the guide's Augments
    // section vanished after every dock/reopen.
    private var loadedAugments by mutableStateOf<AugmentTierData?>(null)
    private var loadedDoubleUp by mutableStateOf<DoubleUpData?>(null)

    // Favorites mirror for the MiniBar: its composition reads this
    // snapshot state so toggling the star recomposes it in place.
    // Refreshed from Prefs on every showMini(), so toggles made in the
    // main app or the panel are picked up on the next MiniBar show.
    private var favoritesState by mutableStateOf<Set<String>>(emptySet())

    // Mode-switch coordination (see applyMode): the window resize
    // and the Compose content flip must not land in different
    // frames. switchToken invalidates stale switch callbacks;
    // the pending listener/runnable are the in-flight switch's
    // completion hooks, cleaned up by whichever of dock(),
    // showPanel(), a newer switch, or onDestroy() comes first.
    private var switchToken = 0
    private var pendingLayoutListener: View.OnLayoutChangeListener? = null
    private var pendingSwitchRunnable: Runnable? = null

    // Same one-at-a-time discipline for the MiniBar expand/collapse
    // resize (toggleMiniExpanded): rapid toggles used to stack
    // layout listeners and postDelayed runnables, and a stale one
    // could un-hide the content mid-resize — the ghosting the
    // alpha deferral exists to prevent.
    private var miniLayoutListener: View.OnLayoutChangeListener? = null
    private var miniShowRunnable: Runnable? = null

    // Sizes the panel window for the current mode. List and guide
    // share a compact corner-panel footprint (LoLCHESS-style) in
    // landscape.
    private fun applyMode(mode: String) {
        val pp = panelParams
        if (pp == null) {
            curMode = mode
            return
        }
        val dm: DisplayMetrics = resources.displayMetrics
        val land = dm.widthPixels > dm.heightPixels
        val newW: Int
        val newH: Int
        // "list" and "guide" share the same compact footprint — the
        // expanded guide matches the list panel's size. A size the
        // user set with the resize grip wins over the preset.
        val saved = savedSize(mode)
        if (saved != null) {
            newW = clampW(saved.first, dm)
            newH = clampH(saved.second, dm)
        } else {
            newW = (dm.widthPixels * (if (land) 0.46 else 0.88)).toInt()
            newH = (dm.heightPixels * (if (land) 0.82 else 0.62)).toInt()
        }
        val sizeChanged = pp.width != newW || pp.height != newH
        pp.width = newW
        pp.height = newH
        // A resize in the other orientation could leave the panel
        // hanging off an edge; pull it back inside the display.
        val (px, py) = clampedPanelPos(pp, pp.x, pp.y)
        pp.x = px
        pp.y = py
        val p = panelRoot
        if (!panelShown || p == null) {
            // Panel not on screen: nothing can ghost. Flip now;
            // showPanel() adds the view at this size.
            switchToken++
            cancelPendingSwitch()
            curMode = mode
            return
        }
        safeUpdateViewLayout(p, pp)
        if (!sizeChanged) {
            // Same footprint (e.g. list <-> guide): no resize to
            // wait for, flip in place.
            switchToken++
            cancelPendingSwitch()
            composeView?.alpha = 1f
            curMode = mode
            return
        }
        // The resize and the content flip used to be fired together
        // and land in different frames: curMode flipped at once, so
        // the new content composed at the OLD window size while the
        // stale surface ghosted over it. (This deferral now only
        // serves list <-> guide switches whose saved sizes differ;
        // the MiniBar has its own window and never resizes.)
        // Now: hide the content with alpha (never detach or GONE —
        // the ComposeView stays attached, its WindowRecomposer
        // stays live and keeps measuring at the new size) and flip
        // curMode only once the panel has actually been laid out at
        // the new bounds. A 100ms fallback covers the layout
        // callback never landing (system-clamped bounds, HyperOS
        // quirks); the token makes any stale callback a no-op.
        val token = ++switchToken
        cancelPendingSwitch()
        composeView?.alpha = 0f
        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, l: Int, t: Int, r: Int, b: Int,
                ol: Int, ot: Int, orr: Int, ob: Int
            ) {
                if (r - l == newW && b - t == newH) finishSwitch(token, mode)
            }
        }
        pendingLayoutListener = listener
        p.addOnLayoutChangeListener(listener)
        val fallback = Runnable { finishSwitch(token, mode) }
        pendingSwitchRunnable = fallback
        p.postDelayed(fallback, 100)
    }

    /** Completes a deferred mode switch: flips the Compose content
     *  to [mode] and unhides it. A stale token (a newer switch, a
     *  dock, a reopen, service destroy) makes this a no-op, so the
     *  ComposeView can never be left hidden by an old callback. */
    private fun finishSwitch(token: Int, mode: String) {
        if (token != switchToken) return
        cancelPendingSwitch()
        curMode = mode
        composeView?.alpha = 1f
    }

    private fun cancelPendingSwitch() {
        pendingLayoutListener?.let { l ->
            panelRoot?.removeOnLayoutChangeListener(l)
        }
        pendingLayoutListener = null
        pendingSwitchRunnable?.let { r -> panelRoot?.removeCallbacks(r) }
        pendingSwitchRunnable = null
    }

    // ----- Resizable panel: per-mode sizes set via the corner grip -----

    private fun clampW(w: Int, dm: DisplayMetrics): Int =
        w.coerceIn(dp(230), max(dp(230), dm.widthPixels - dp(8)))

    private fun clampH(h: Int, dm: DisplayMetrics): Int =
        h.coerceIn(dp(180), max(dp(180), dm.heightPixels - dp(24)))

    /** Orientation suffix for saved sizes: a portrait grip-size must
     *  not be reapplied (clamped) as the landscape size and vice versa. */
    private fun orientSuffix(): String {
        val dm: DisplayMetrics = resources.displayMetrics
        return if (dm.widthPixels > dm.heightPixels) "_land" else "_port"
    }

    private fun savedSize(mode: String): Pair<Int, Int>? {
        val sp = getSharedPreferences("overlay", android.content.Context.MODE_PRIVATE)
        val suffix = orientSuffix()
        var w = sp.getInt("w_${mode}$suffix", 0)
        var h = sp.getInt("h_${mode}$suffix", 0)
        if (w <= 0 || h <= 0) {
            // Legacy unsuffixed keys (pre-orientation sizes): read once,
            // they get superseded by the suffixed key on next resize.
            w = sp.getInt("w_$mode", 0)
            h = sp.getInt("h_$mode", 0)
        }
        return if (w > 0 && h > 0) Pair(w, h) else null
    }

    private fun saveSize(mode: String, w: Int, h: Int) {
        getSharedPreferences("overlay", android.content.Context.MODE_PRIVATE)
            .edit()
            .putInt("w_$mode${orientSuffix()}", w)
            .putInt("h_$mode${orientSuffix()}", h)
            .apply()
    }

    /** The bottom-right resize grip: three diagonal lines in the corner. */
    private inner class ResizeGripView : View(this@OverlayService) {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9AA3B5.toInt()
            strokeWidth = dp(2).toFloat()
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
        }

        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val pad = dp(7).toFloat()
            for (i in 0..2) {
                val off = i * dp(6).toFloat()
                canvas.drawLine(w - pad - off, h - pad, w - pad, h - pad - off, paint)
            }
        }
    }

    /** Dragging the grip resizes the panel window live; on release the
     *  size is remembered for the current mode (list / guide). */
    private inner class ResizeTouch : View.OnTouchListener {
        private var startW = 0
        private var startH = 0
        private var downX = 0f
        private var downY = 0f
        private var moved = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val pp = panelParams ?: return false
            val root = panelRoot ?: return false
            return when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startW = pp.width
                    startH = pp.height
                    downX = e.rawX
                    downY = e.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dm: DisplayMetrics = resources.displayMetrics
                    pp.width = clampW(startW + (e.rawX - downX).roundToInt(), dm)
                    pp.height = clampH(startH + (e.rawY - downY).roundToInt(), dm)
                    if (panelShown) {
                        safeUpdateViewLayout(root, pp)
                    }
                    moved = true
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (moved) {
                        saveSize(curMode, pp.width, pp.height)
                    }
                    true
                }
                else -> false
            }
        }
    }

    /** Rotation while a window is attached: clamp every attached
     *  window back inside the new display bounds instead of leaving
     *  stale-orientation sizes/positions until the next show. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        val dm: DisplayMetrics = resources.displayMetrics
        panelParams?.let { pp ->
            pp.width = clampW(pp.width, dm)
            pp.height = clampH(pp.height, dm)
            val (x, y) = clampedPanelPos(pp, pp.x, pp.y)
            pp.x = x; pp.y = y
            if (panelShown) panelRoot?.let { safeUpdateViewLayout(it, pp) }
        }
        miniParams?.let { mp ->
            // Width is orientation-derived (0.52 landscape /
            // 0.88 portrait, as in showMini), not just clamped:
            // clamping alone kept the portrait width in
            // landscape when rotating with the bar up.
            val land = dm.widthPixels > dm.heightPixels
            mp.width = (dm.widthPixels * (if (land) 0.52 else 0.88)).toInt()
            mp.height = miniHeight()
            val (x, y) = clampedMiniPos(mp.x, mp.y)
            mp.x = x; mp.y = y
            if (miniShown) miniRoot?.let { safeUpdateViewLayout(it, mp) }
        }
        tabParams?.let { tp ->
            tp.y = tp.y.coerceIn(0, max(0, dm.heightPixels - tp.height))
            if (tabAttached) {
                // Re-snap to its remembered edge: clamping x alone
                // left a right tab floating in from the edge after
                // rotating to the wider orientation.
                val left = getSharedPreferences(
                    "overlay", android.content.Context.MODE_PRIVATE
                ).getBoolean("tab_left", false)
                placeTab(left, tp.y)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        CrashLog.install(this)
        startAsForeground()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        showTab()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE_TAB -> {
                appInForeground = true
                // While a window is open the tab is already hidden;
                // the flag alone covers that case (dock() checks it).
                if (!anyWindowShown) hideTab()
            }
            ACTION_SHOW_TAB -> {
                appInForeground = false
                if (!anyWindowShown) showTab()
            }
            ACTION_SHOW_SIDEBAR -> {
                // The app is leaving the foreground (its activity is
                // finishing right after sending this), so clear the
                // foreground flag BEFORE dock(): dock() hides the tab
                // again while the flag is set. MainActivity.onStop
                // then sends ACTION_SHOW_TAB, which lands on the same
                // end state (flag clear, tab shown; showTab() is
                // idempotent), so the two intents cannot race.
                appInForeground = false
                if (anyWindowShown) dock() else showTab()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        switchToken++
        cancelPendingSwitch()
        val t = tab
        if (t != null && tabAttached) {
            safeRemoveView(t)
            tabAttached = false
            tab = null
        }
        // Dispose both windows' compositions explicitly before
        // the shared owners are destroyed.
        hidePanelWindow()
        hideMiniWindow()
        owners?.destroy()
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
            .setContentText("Tap the tab at the screen edge to open your comp guide over the game.")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pi)
            .build()
        // Guarded: on Android 12+ a background start can throw
        // ForegroundServiceStartNotAllowedException, and an
        // unguarded throw here kills the whole overlay service.
        // The windows still work without the foreground promotion.
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(7, n)
            }
        } catch (e: Exception) {
            android.util.Log.w("TftOverlay", "startForeground failed", e)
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

    // ----- The edge tab: the float's only resting state -----

    private fun makeTab(): TextView {
        tab?.let { return it }
        val t = TextView(this)
        tab = t
        t.gravity = Gravity.CENTER
        t.setTextColor(0xFFC6CCDC.toInt())
        t.textSize = 16f
        t.setOnTouchListener(TabTouch())
        val tp = WindowManager.LayoutParams(
            dp(22), dp(58), overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        tabParams = tp
        tp.gravity = Gravity.TOP or Gravity.START
        // Flush against the physical edge even on the cutout side:
        // without this, the system insets the window away from the
        // punch-hole edge in landscape, so a left-docked tab floated
        // ~a cutout-width in from the edge while the right side sat
        // flush. x=0 alone doesn't override the cutout inset.
        if (Build.VERSION.SDK_INT >= 28) {
            tp.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return t
    }

    /** Positions the tab on an edge at the given height, attaches it
     *  if needed, and remembers the spot. */
    private fun placeTab(left: Boolean, y: Int) {
        val dm: DisplayMetrics = resources.displayMetrics
        val t = makeTab()
        val tp = tabParams ?: return
        t.background = tabBackground(left)
        t.text = if (left) "›" else "‹"
        tp.x = if (left) 0 else dm.widthPixels - tp.width
        tp.y = y.coerceIn(0, dm.heightPixels - tp.height)
        if (tabAttached) {
            safeUpdateViewLayout(t, tp)
        } else {
            tabAttached = safeAddView(t, tp)
        }
        getSharedPreferences("overlay", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("tab_left", left).putInt("tab_y", tp.y).apply()
    }

    /** Shows the tab at its remembered spot (right edge by default). */
    private fun showTab() {
        if (tabAttached) return
        val sp = getSharedPreferences("overlay", android.content.Context.MODE_PRIVATE)
        val dm: DisplayMetrics = resources.displayMetrics
        val left = sp.getBoolean("tab_left", false)
        val y = sp.getInt("tab_y", (dm.heightPixels * 0.35f).toInt())
        placeTab(left, y)
    }

    private fun hideTab() {
        val t = tab
        if (t != null && tabAttached) {
            safeRemoveView(t)
            tabAttached = false
        }
    }

    /** The tab: tap opens the panel; drag repositions it, snapping to
     *  the nearest edge on release. */
    private inner class TabTouch : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var downX = 0f
        private var downY = 0f
        private var downT = 0L

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            val tp = tabParams ?: return false
            val t = tab ?: return false
            val dm: DisplayMetrics = resources.displayMetrics
            return when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = tp.x
                    startY = tp.y
                    downX = e.rawX
                    downY = e.rawY
                    downT = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    tp.x = (startX + (e.rawX - downX).roundToInt())
                        .coerceIn(0, dm.widthPixels - tp.width)
                    tp.y = (startY + (e.rawY - downY).roundToInt())
                        .coerceIn(0, dm.heightPixels - tp.height)
                    if (tabAttached) {
                        safeUpdateViewLayout(t, tp)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = abs(e.rawX - downX) > dp(8) ||
                        abs(e.rawY - downY) > dp(8)
                    if (!moved && System.currentTimeMillis() - downT < 350) {
                        reopenLastWindow()
                    } else {
                        val left = tp.x + tp.width / 2 < dm.widthPixels / 2
                        placeTab(left, tp.y)
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    // System stole the gesture mid-drag (heads-up
                    // notification, another window): snap to the
                    // nearest edge like UP, but never count as tap.
                    // Without this the tab stranded mid-screen.
                    val left = tp.x + tp.width / 2 < dm.widthPixels / 2
                    placeTab(left, tp.y)
                    true
                }
                else -> false
            }
        }
    }

    private fun showPanel() {
        lastWindow = "panel"
        // Mutual exclusion: the MiniBar window goes away first.
        hideMiniWindow()
        // Drop any switch callback left over from before the dock,
        // and make sure the content starts visible.
        switchToken++
        cancelPendingSwitch()
        composeView?.alpha = 1f
        if (panel == null) {
            buildPanel()
        }
        if (composeView == null) {
            // Reopen after a dock: build a FRESH ComposeView (see
            // createComposeView for why the detached one is never
            // reused). The owners are the service's, still RESUMED.
            val own = owners ?: return
            val cv = createComposeView(own)
            composeView = cv
            panel?.addView(
                cv, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            )
        }
        if (!panelShown) {
            applyMode(curMode)
            // Reopening in the other orientation than the panel
            // was dragged in: keep it fully on-screen.
            val pp = panelParams
            if (pp != null) {
                val (cx, cy) = clampedPanelPos(pp, pp.x, pp.y)
                pp.x = cx
                pp.y = cy
            }
            // The tab must not overlap the panel; it returns on dock.
            hideTab()
            val p = panelRoot ?: return
            // User-set panel opacity (Settings → Floating panel).
            p.alpha = Prefs.overlayOpacity(this)
            panelShown = safeAddView(p, panelParams)
            // Add failed (permission revoked): bring the tab back
            // instead of leaving no window at all.
            if (!panelShown) showTab()
        }
    }

    /** The edge tab reopens whichever window was up at dock time. */
    private fun reopenLastWindow() {
        if (lastWindow == "mini" && current != null) showMini() else showPanel()
    }

    /** Removes the panel window and disposes its ComposeView (the
     *  fresh-ComposeView-on-show pattern: a detached ComposeView's
     *  WindowRecomposer is cancelled by removeView(), and reusing
     *  it revives a composition whose clicks and recompositions are
     *  dead). Everything worth keeping lives in the service fields. */
    /** Search keyboard focus: the panel is FLAG_NOT_FOCUSABLE so it
     *  never steals window focus from the game, but a non-focusable
     *  window cannot show the IME. Drop the flag only while the
     *  search field is focused; ADJUST_RESIZE shrinks the panel
     *  above the keyboard instead of hiding results behind it. */
    private fun setPanelSearchFocus(focused: Boolean) {
        val pp = panelParams ?: return
        pp.softInputMode =
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        pp.flags = if (focused) {
            pp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            pp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        val root = panelRoot
        if (panelShown && root != null) safeUpdateViewLayout(root, pp)
    }

    private fun hidePanelWindow() {
        // Never reopen focusable: a stale search focus must not let
        // the panel steal focus from the game on the next show.
        panelParams?.let { pp ->
            pp.flags = pp.flags or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (!panelShown) return
        switchToken++
        cancelPendingSwitch()
        val p = panelRoot ?: return
        safeRemoveView(p)
        panelShown = false
        composeView?.let { cv ->
            cv.disposeComposition()
            (cv.parent as? android.view.ViewGroup)?.removeView(cv)
        }
        composeView = null
    }

    /** Removes the MiniBar window and disposes its ComposeView,
     *  same pattern as hidePanelWindow(). */
    private fun hideMiniWindow() {
        if (!miniShown) return
        val r = miniRoot ?: return
        safeRemoveView(r)
        miniShown = false
        miniComposeView?.let { cv ->
            cv.disposeComposition()
            (cv.parent as? android.view.ViewGroup)?.removeView(cv)
        }
        miniComposeView = null
    }

    /** MiniBar window height for the current expand state. The
     *  expanded height is fixed at 420dp (capped at 85% of the
     *  screen so landscape never swallows the game); the guide
     *  panel scrolls inside it. */
    private fun miniHeight(): Int {
        if (!miniExpanded) return dp(100)
        val dm: DisplayMetrics = resources.displayMetrics
        return min(dp(420), (dm.heightPixels * 0.85f).toInt())
    }

    /** Flips the MiniBar expand state, persists it, and resizes
     *  the window. The resize uses the same alpha-deferral as
     *  applyMode: content hidden while the window changes size,
     *  shown again once laid out at the new bounds, so the stale
     *  surface never ghosts. The un-hide fires on the first
     *  layout pass at the new bounds, with a short 32ms
     *  fallback so content can never
     *  stay hidden if neither fires; the old 100ms fallback made
     *  every toggle visibly blink. */
    private fun toggleMiniExpanded() {
        miniExpanded = !miniExpanded
        getSharedPreferences("overlay", android.content.Context.MODE_PRIVATE)
            .edit().putBoolean("mini_expanded", miniExpanded).apply()
        val mp = miniParams ?: return
        val root = miniRoot ?: return
        mp.height = miniHeight()
        val (x, y) = clampedMiniPos(mp.x, mp.y)
        mp.x = x
        mp.y = y
        if (!miniShown) return
        miniComposeView?.alpha = 0f
        // Cancel the previous toggle's completion hooks first, so
        // only this resize's listener/runnable can un-hide.
        miniLayoutListener?.let { root.removeOnLayoutChangeListener(it) }
        miniShowRunnable?.let { root.removeCallbacks(it) }
        safeUpdateViewLayout(root, mp)
        val show = Runnable {
            miniComposeView?.alpha = 1f
            miniLayoutListener?.let { root.removeOnLayoutChangeListener(it) }
            miniLayoutListener = null
            miniShowRunnable = null
        }
        val listener = object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                v: View, l: Int, t: Int, r: Int, b: Int,
                ol: Int, ot: Int, orr: Int, ob: Int
            ) {
                // Any layout pass at new bounds ends the deferral;
                // requiring an exact height match meant a capped
                // or rounded window height never matched and every
                // toggle waited out the fallback delay (the blink).
                if (b - t != ob - ot) {
                    root.removeCallbacks(show)
                    show.run()
                }
            }
        }
        miniLayoutListener = listener
        miniShowRunnable = show
        root.addOnLayoutChangeListener(listener)
        // Fallback only: guards the case where no layout pass
        // ever runs, so content can never stay hidden.
        root.postDelayed(show, 32)
    }

    /** Shows the MiniBar in its own window, hiding the panel.
     *  The bar renders from the service's loaded data and selected
     *  comp; without them there is nothing to show (unreachable in
     *  practice — selecting a comp requires the loaded list — so
     *  the panel, which loads the data, is the fallback). */
    private fun showMini() {
        val duReady = currentDuId != null &&
            loadedDoubleUp?.comps?.any { it.id == currentDuId } == true
        if (!duReady && (current == null || loadedData == null)) {
            showPanel()
            return
        }
        lastWindow = "mini"
        hidePanelWindow()
        favoritesState = Prefs.favorites(this)
        // Remember the last expand state (user decision 2026-12-13).
        miniExpanded = getSharedPreferences(
            "overlay", android.content.Context.MODE_PRIVATE
        ).getBoolean("mini_expanded", false)
        if (miniRoot == null) {
            buildMini()
        }
        if (miniComposeView == null) {
            // Fresh ComposeView on every show, same as the panel:
            // the one from the last show was disposed on hide.
            val own = owners ?: return
            val cv = createMiniComposeView(own)
            miniComposeView = cv
            miniRoot?.addView(
                cv, android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        val mp = miniParams ?: return
        // Recompute the width for the current orientation and clamp
        // the remembered spot on-screen: rotating between the
        // launcher (portrait) and the game (landscape) must never
        // leave the bar off-screen.
        val dm: DisplayMetrics = resources.displayMetrics
        val land = dm.widthPixels > dm.heightPixels
        mp.width = (dm.widthPixels * (if (land) 0.52 else 0.88)).toInt()
        mp.height = miniHeight()
        val sp = getSharedPreferences("overlay", android.content.Context.MODE_PRIVATE)
        val (x, y) = clampedMiniPos(
            sp.getInt("mini_x", dp(10)),
            sp.getInt("mini_y", dp(90))
        )
        mp.x = x
        mp.y = y
        if (!miniShown) {
            // The tab must not overlap the bar; it returns on dock.
            hideTab()
            val r = miniRoot ?: return
            // User-set panel opacity (Settings → Floating panel).
            r.alpha = Prefs.overlayOpacity(this)
            miniShown = safeAddView(r, mp)
            if (!miniShown) showTab()
        }
    }

    /** Clamps a MiniBar position so the bar stays fully on-screen
     *  for the current display metrics. */
    private fun clampedMiniPos(x: Int, y: Int): Pair<Int, Int> {
        val dm: DisplayMetrics = resources.displayMetrics
        val w = miniParams?.width ?: (dm.widthPixels * 0.88f).toInt()
        val h = miniParams?.height ?: dp(100)
        return Pair(
            x.coerceIn(0, max(0, dm.widthPixels - w)),
            y.coerceIn(0, max(0, dm.heightPixels - h))
        )
    }

    /** Clamps a panel position so the panel stays fully
     *  on-screen for the current display metrics (the MiniBar has
     *  clampedMiniPos; without this the panel could be dragged
     *  off an edge and stranded there across an orientation
     *  switch). */
    private fun clampedPanelPos(
        params: WindowManager.LayoutParams, x: Int, y: Int
    ): Pair<Int, Int> {
        val dm: DisplayMetrics = resources.displayMetrics
        return Pair(
            x.coerceIn(0, max(0, dm.widthPixels - params.width)),
            y.coerceIn(0, max(0, dm.heightPixels - params.height))
        )
    }

    /** Builds the MiniBar window's root and params (once; the
     *  ComposeView inside is recreated on every show). */
    private fun buildMini() {
        val root = MiniRootLayout()
        miniRoot = root
        root.setBackgroundColor(0xFF1D2026.toInt())
        // Rounded corners, same treatment as the panel window.
        root.clipToOutline = true
        root.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(16).toFloat())
            }
        }
        val own = ensureOwners()
        root.setViewTreeLifecycleOwner(own)
        root.setViewTreeViewModelStoreOwner(own)
        root.setViewTreeSavedStateRegistryOwner(own)
        val dm: DisplayMetrics = resources.displayMetrics
        val land = dm.widthPixels > dm.heightPixels
        val w = (dm.widthPixels * (if (land) 0.52 else 0.88)).toInt()
        // NOT_FOCUSABLE (like the tab): interacting with the bar
        // must never steal window focus from the game underneath.
        // NOT_TOUCH_MODAL keeps touches outside the bar playable.
        val mp = WindowManager.LayoutParams(
            w, miniHeight(), overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        miniParams = mp
        mp.gravity = Gravity.TOP or Gravity.START
        mp.x = dp(10)
        mp.y = dp(90)
    }

    /** A fresh ComposeView hosting ONLY the MiniBar composable,
     *  fed directly from the service's loaded data and selected
     *  comp — no list/guide states, no load effects: the panel's
     *  composition owns loading and refreshing. */
    private fun createMiniComposeView(own: OverlayOwners): ComposeView {
        val cv = ComposeView(this)
        cv.setViewTreeLifecycleOwner(own)
        cv.setViewTreeViewModelStoreOwner(own)
        cv.setViewTreeSavedStateRegistryOwner(own)
        cv.setContent {
            TftTheme(
                dynamic = Prefs.monet(this@OverlayService),
                dark = when (Prefs.themeMode(this@OverlayService)) {
                    Prefs.THEME_LIGHT -> false
                    Prefs.THEME_SYSTEM -> isSystemInDarkTheme()
                    else -> true
                }
            ) {
                val d = loadedData
                val cur = current
                val duComp = loadedDoubleUp?.comps
                    ?.firstOrNull { it.id == currentDuId }
                if (duComp != null) {
                    DoubleUpMiniBar(
                        duComp,
                        expanded = miniExpanded,
                        initialScroll =
                            if (savedMiniSlug == "du:" + duComp.id)
                                savedMiniScroll else 0,
                        onScrollChanged = { slug, v ->
                            savedMiniSlug = slug; savedMiniScroll = v
                        },
                        onToggleExpand = { toggleMiniExpanded() },
                        onCopy = { copyFromOverlay(it) },
                        onList = { backToList() },
                        onDock = { dock() },
                        onStop = { stopSelf() },
                        stats = loadedStats
                    )
                } else if (d != null && cur != null) {
                    MiniBar(
                        d, cur.first, cur.second, cur.third,
                        favorite = cur.third in favoritesState,
                        onToggleFavorite = {
                            favoritesState = Prefs.toggleFavorite(this@OverlayService, cur.third)
                        },
                        expanded = miniExpanded,
                        augmentData = loadedAugments,
                        stats = loadedStats,
                        initialScroll =
                            if (savedMiniSlug == cur.third) savedMiniScroll else 0,
                        onScrollChanged = { slug, v ->
                            savedMiniSlug = slug; savedMiniScroll = v
                        },
                        onToggleExpand = { toggleMiniExpanded() },
                        onOpenComp = { sel ->
                            current = sel
                            currentDuId = null
                            favoritesState = Prefs.favorites(this@OverlayService)
                        },
                        onCopy = { copyFromOverlay(it) },
                        onList = { backToList() },
                        onDock = { dock() },
                        onStop = { stopSelf() }
                    )
                } else {
                    // Unreachable in practice (showMini guards on
                    // data + comp): a plain themed bar rather than
                    // a broken composition.
                    Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        Text(
                            cur?.first ?: "",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.align(Alignment.CenterStart)
                                .padding(start = 12.dp)
                        )
                    }
                }
            }
        }
        return cv
    }

    /**
     * Shared drag behaviour for both overlay window roots: a drag
     * starting in the window's grip zone moves the window, but is
     * intercepted only once it passes a small slop, so taps and
     * buttons in the zone still work. A quick upward fling docks
     * (the <500ms duration guard matters: a slow upward drag to
     * reposition near the top must not dock). Subclasses supply
     * only what differs: the grip zone, which window params move,
     * how the position clamps, and what happens on release.
     */
    private abstract inner class DragRootLayout :
        android.widget.FrameLayout(this@OverlayService) {
        private var dragStartX = 0f
        private var dragStartY = 0f
        private var dragWinX = 0
        private var dragWinY = 0
        private var dragCandidate = false
        private var dragging = false
        private var dragDownT = 0L

        /** True when a touch-down at (x, y) may become a window drag. */
        protected abstract fun isGripZone(x: Float, y: Float): Boolean

        /** The window params this root drags, or null when not shown. */
        protected abstract fun windowParams(): WindowManager.LayoutParams?

        /** Clamp a dragged position on-screen for this window. */
        protected abstract fun clampDrag(
            params: WindowManager.LayoutParams, x: Int, y: Int
        ): Pair<Int, Int>

        /** Apply a dragged position to the window. */
        protected open fun applyDrag(params: WindowManager.LayoutParams) {
            safeUpdateViewLayout(this, params)
        }

        /** Release without docking (persist the spot, if this window does). */
        protected open fun onDragReleased(params: WindowManager.LayoutParams?) {}

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            return when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragCandidate = isGripZone(ev.x, ev.y)
                    dragging = false
                    dragDownT = System.currentTimeMillis()
                    dragStartX = ev.rawX
                    dragStartY = ev.rawY
                    val p = windowParams()
                    if (p != null) {
                        dragWinX = p.x
                        dragWinY = p.y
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
                val p = windowParams()
                when (ev.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        if (p != null) {
                            val (x, y) = clampDrag(
                                p,
                                dragWinX + (ev.rawX - dragStartX).roundToInt(),
                                dragWinY + (ev.rawY - dragStartY).roundToInt()
                            )
                            p.x = x
                            p.y = y
                            applyDrag(p)
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val dy = ev.rawY - dragStartY
                        val dx = ev.rawX - dragStartX
                        dragging = false
                        dragCandidate = false
                        if (ev.actionMasked == MotionEvent.ACTION_UP &&
                            dy < -dp(50) && abs(dy) > abs(dx) * 1.2f &&
                            System.currentTimeMillis() - dragDownT < 500
                        ) {
                            dock()
                        } else {
                            onDragReleased(p)
                        }
                        return true
                    }
                    else -> return true
                }
            }
            return super.onTouchEvent(ev)
        }
    }

    /** The MiniBar window's root: drags the bar by its grip zone
     *  (left part of the title row), like the old in-panel mini
     *  mode. The dragged spot is the bar's own (mini_x / mini_y,
     *  never the panel's w_/h_ size keys), clamped on-screen. */
    private inner class MiniRootLayout : DragRootLayout() {
        override fun isGripZone(x: Float, y: Float): Boolean =
            // The whole badge + name region is the grip; 208dp
            // from the right edge stays clear of the six action
            // buttons (188dp + padding).
            x < width - dp(208) && y < dp(52)

        override fun windowParams(): WindowManager.LayoutParams? = miniParams

        override fun clampDrag(
            params: WindowManager.LayoutParams, x: Int, y: Int
        ): Pair<Int, Int> = clampedMiniPos(x, y)

        override fun applyDrag(params: WindowManager.LayoutParams) {
            val root = miniRoot
            if (miniShown && root != null) {
                safeUpdateViewLayout(root, params)
            }
        }

        override fun onDragReleased(params: WindowManager.LayoutParams?) {
            if (params != null) {
                getSharedPreferences(
                    "overlay", android.content.Context.MODE_PRIVATE
                ).edit()
                    .putInt("mini_x", params.x).putInt("mini_y", params.y)
                    .apply()
            }
        }
    }

    /** The panel window's root: drags starting in the top 52dp
     *  zone move the panel, replacing the old visible 26dp drag
     *  strip so the content reaches the panel's top edge. Taps on
     *  the — / ✕ buttons (list) and the back / — / ✕ bar (guide)
     *  still work; a scroll that starts in the top zone becomes
     *  a panel drag instead. */
    private inner class PanelRootLayout : DragRootLayout() {
        override fun isGripZone(x: Float, y: Float): Boolean = y < dp(52)

        override fun windowParams(): WindowManager.LayoutParams? = panelParams

        override fun clampDrag(
            params: WindowManager.LayoutParams, x: Int, y: Int
        ): Pair<Int, Int> = clampedPanelPos(params, x, y)
    }

    // ----- Edge dock: swipe up tucks the float into a slim edge tab -----

    private fun tabBackground(left: Boolean): GradientDrawable {
        val r = dp(10).toFloat()
        // Corner radii order: TL, TR, BR, BL (x/y pairs). Only the
        // corners facing into the screen are rounded.
        val radii = if (left) {
            floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        } else {
            floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(0xFF2A2F3A.toInt())
            cornerRadii = radii
        }
    }

    /** Tucks the float into the edge tab, whichever window is up.
     *  Triggered by a swipe up on the panel handle or the mini
     *  bar, or by the — button in either window. */
    private fun dock() {
        if (!anyWindowShown) return
        // Both windows go away (their ComposeViews are disposed;
        // state worth keeping lives in this service's fields), and
        // the tab returns to its PERSISTED spot (tab_left / tab_y,
        // which only a user drag of the tab itself updates — it
        // used to be placed at the docking panel's vertical center,
        // which made it jump between docks).
        hidePanelWindow()
        hideMiniWindow()
        showTab()
        // "Hide overlay while app is open": if TFT Comps itself is in
        // the foreground, the tab stays tucked away until it leaves.
        if (appInForeground) hideTab()
    }

    /** Lifecycle/viewmodel/saved-state owners for the overlay's ComposeView. */
    private fun selectComp(sel: Triple<String, String, String>) {
        current = sel
        currentDuId = null
        showMini()
    }

    private fun selectDoubleUp(comp: DuComp) {
        currentDuId = comp.id
        current = null
        savedOverlayTab = "doubleup"
        showMini()
    }

    private fun closeGuide() {
        showMini()
    }

    private fun backToList() {
        // Land on the tab the pinned comp came from.
        savedOverlayTab = if (currentDuId != null) "doubleup" else "comps"
        if (currentDuId != null) savedDuDetailId = null
        applyMode("list")
        showPanel()
    }

    private fun copyFromOverlay(text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("team code", text))
        Toast.makeText(this, "Team code copied", Toast.LENGTH_SHORT).show()
    }

    /** A fresh ComposeView hosting the overlay content. A NEW one is
     *  created on the first show and on every reopen from the edge
     *  tab: reusing the view that dock() detached left its
     *  composition bound to the WindowRecomposer that removeView()
     *  cancelled, so the reopened panel redrew its last frame while
     *  every click handler and recomposition stayed dead (the
     *  TESTING_59/60 freeze). The default composition strategy
     *  (dispose on detach) applies. Everything that must survive a
     *  dock — mode, current comp, scroll ints — lives in this
     *  service's fields, and the owners stay RESUMED for the
     *  service's whole life, so recreation loses nothing. */
    private fun createComposeView(own: OverlayOwners): ComposeView {
        val cv = ComposeView(this)
        cv.setViewTreeLifecycleOwner(own)
        cv.setViewTreeViewModelStoreOwner(own)
        cv.setViewTreeSavedStateRegistryOwner(own)
        cv.setContent {
            TftTheme(
                dynamic = Prefs.monet(this@OverlayService),
                dark = when (Prefs.themeMode(this@OverlayService)) {
                    Prefs.THEME_LIGHT -> false
                    Prefs.THEME_SYSTEM -> isSystemInDarkTheme()
                    else -> true
                }
            ) {
                OverlayContent(
                    context = this@OverlayService,
                    curMode = curMode,
                    current = current,
                    onCurrentChange = { current = it },
                    onSelectComp = { selectComp(it) },
                    onCloseGuide = { closeGuide() },
                    onCopy = { copyFromOverlay(it) },
                    onDock = { dock() },
                    onStop = { stopSelf() },
                    initialListIndex = savedListIndex,
                    initialListOffset = savedListOffset,
                    onListScrollChanged = { i, o ->
                        savedListIndex = i; savedListOffset = o
                    },
                    initialGuideScroll =
                        if (savedGuideSlug == current?.third) savedGuideScroll else 0,
                    initialGuideSlug = savedGuideSlug,
                    onGuideScrollChanged = { slug, v ->
                        savedGuideSlug = slug; savedGuideScroll = v
                    },
                    initialData = loadedData,
                    initialStats = loadedStats,
                    initialAugments = loadedAugments,
                    initialDoubleUp = loadedDoubleUp,
                    onDataLoaded = { d, s, a, du ->
                        loadedData = d; loadedStats = s
                        loadedAugments = a; loadedDoubleUp = du
                    },
                    initialTab = savedOverlayTab,
                    onTabChanged = { savedOverlayTab = it },
                    initialDuDetailId = savedDuDetailId,
                    onDuDetailChanged = { savedDuDetailId = it },
                    onSelectDoubleUp = { selectDoubleUp(it) },
                    initialDuListIndex = savedDuListIndex,
                    initialDuListOffset = savedDuListOffset,
                    onDuListScrollChanged = { i, o ->
                        savedDuListIndex = i; savedDuListOffset = o
                    },
                    initialDuDetailScroll =
                        if (savedDuDetailScrollId == savedDuDetailId)
                            savedDuDetailScroll else 0,
                    onDuDetailScrollChanged = { id, v ->
                        savedDuDetailScrollId = id
                        savedDuDetailScroll = v
                    },
                    onSearchFocusChange = { focused ->
                        setPanelSearchFocus(focused)
                    },
                    onOpenExternal = { slug ->
                        try {
                            val i = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(
                                    "https://tftacademy.com/tierlist/comps/" + Uri.encode(slug)
                                )
                            )
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            startActivity(i)
                        } catch (e: ActivityNotFoundException) {
                            // No browser installed: nothing sensible to show.
                        }
                    }
                )
            }
        }
        return cv
    }

    /** The shared lifecycle/viewmodel/saved-state owners for both
     *  windows' ComposeViews: created once, RESUMED for the whole
     *  life of the service, destroyed in onDestroy(). */
    private fun ensureOwners(): OverlayOwners {
        owners?.let { return it }
        val own = OverlayOwners()
        owners = own
        own.create()
        own.resume()
        return own
    }

    private fun buildPanel() {
        // The window's root view is a plain wrapper: Compose's window
        // recomposer resolves the view-tree owners from the root view
        // of the window, so the owners live on this wrapper (and, for
        // good measure, on the panel and the ComposeView too).
        val root = PanelRootLayout()
        panelRoot = root
        val p = LinearLayout(this)
        panel = p
        p.orientation = LinearLayout.VERTICAL
        p.setBackgroundColor(0xFF1D2026.toInt())
        // Rounded corners for the whole floating window: clip the panel
        // to a round-rect outline; the window is translucent, so the
        // corners show the game through them.
        p.clipToOutline = true
        p.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(16).toFloat())
            }
        }

        // No visible drag strip: the content fills the panel to
        // the top edge and PanelRootLayout turns drags starting
        // in the top zone into panel moves (taps still reach the
        // — / ✕ and back buttons underneath).

        val own = ensureOwners()
        // Register the owners on every level of the window hierarchy:
        // the wrapper root (where the window recomposer looks), the
        // panel, and the ComposeView itself.
        root.setViewTreeLifecycleOwner(own)
        root.setViewTreeViewModelStoreOwner(own)
        root.setViewTreeSavedStateRegistryOwner(own)
        p.setViewTreeLifecycleOwner(own)
        p.setViewTreeViewModelStoreOwner(own)
        p.setViewTreeSavedStateRegistryOwner(own)
        val cv = createComposeView(own)
        composeView = cv
        p.addView(
            cv, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        root.addView(
            p, android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        // Resize grip in the panel's bottom-right corner.
        val gr = ResizeGripView()
        grip = gr
        gr.setOnTouchListener(ResizeTouch())
        val glp = android.widget.FrameLayout.LayoutParams(
            dp(34), dp(34), Gravity.BOTTOM or Gravity.END
        )
        glp.rightMargin = dp(2)
        glp.bottomMargin = dp(2)
        root.addView(gr, glp)

        val dm0: DisplayMetrics = resources.displayMetrics
        val land0 = dm0.widthPixels > dm0.heightPixels
        val w = (dm0.widthPixels * (if (land0) 0.46 else 0.88)).toInt()
        val hh = (dm0.heightPixels * (if (land0) 0.82 else 0.62)).toInt()
        // FLAG_NOT_TOUCH_MODAL is essential: without it the overlay is
        // touch-modal and swallows every touch outside its bounds, so
        // the game underneath can't be played while the float is open.
        // FLAG_NOT_FOCUSABLE (like the tab/MiniBar already set) keeps
        // the panel from ever stealing window focus from the game;
        // touches on the panel itself still work.
        val pp = WindowManager.LayoutParams(
            w, hh, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        panelParams = pp
        pp.softInputMode =
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        pp.gravity = Gravity.TOP or Gravity.START
        pp.x = dp(10)
        // Landscape (in-game): sit near the top so the panel clears
        // the game's own HUD; portrait keeps the lower default.
        pp.y = if (land0) dp(16) else dp(90)
    }
}
