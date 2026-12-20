package com.tftcomps.app

import com.tftcomps.app.data.*
import com.tftcomps.app.service.OverlayService
import com.tftcomps.app.ui.*
import com.tftcomps.app.ui.guide.*
import com.tftcomps.app.ui.stats.*
import com.tftcomps.app.util.*

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /** Update waiting on the user granting "install unknown apps". */
    private var pendingUpdate: UpdateInfo? = null

    private fun persistPendingUpdate(info: UpdateInfo) {
        Prefs.setString(this, Prefs.PENDING_UPDATE_VERSION, info.version)
        Prefs.setString(this, Prefs.PENDING_UPDATE_URL, info.apkUrl)
        Prefs.setString(this, Prefs.PENDING_UPDATE_DIGEST, info.digest ?: "")
    }

    private fun clearPendingUpdate() {
        Prefs.setString(this, Prefs.PENDING_UPDATE_VERSION, "")
        Prefs.setString(this, Prefs.PENDING_UPDATE_URL, "")
        Prefs.setString(this, Prefs.PENDING_UPDATE_DIGEST, "")
    }

    private fun restorePendingUpdate(): UpdateInfo? {
        val version = Prefs.getString(this, Prefs.PENDING_UPDATE_VERSION)
        val url = Prefs.getString(this, Prefs.PENDING_UPDATE_URL)
        if (version.isBlank() || url.isBlank()) return null
        val digest = Prefs.getString(this, Prefs.PENDING_UPDATE_DIGEST).ifBlank { null }
        return UpdateInfo(version, "", url, digest)
    }

    override fun onResume() {
        super.onResume()
        // Survive process death on the "install unknown apps" screen:
        // the pending update was persisted when the user accepted it.
        if (pendingUpdate == null) pendingUpdate = restorePendingUpdate()
        val pending = pendingUpdate
        if (pending != null && GitHubUpdater.canInstall(this)) {
            pendingUpdate = null
            clearPendingUpdate()
            downloadAndInstall(pending)
        }
        // "Hide overlay while app is open": tuck the floating tab away
        // while TFT Comps itself is in the foreground.
        if (Prefs.hideOverlayInApp(this) && OverlayService.isRunning) {
            startService(
                Intent(this, OverlayService::class.java)
                    .setAction(OverlayService.ACTION_HIDE_TAB)
            )
        }
    }

    override fun onStop() {
        super.onStop()
        // ...and bring the floating tab back when the app leaves the
        // foreground, if the overlay is running.
        if (Prefs.hideOverlayInApp(this) && OverlayService.isRunning) {
            startService(
                Intent(this, OverlayService::class.java)
                    .setAction(OverlayService.ACTION_SHOW_TAB)
            )
        }
    }

    /** Opens a URL in whatever app can handle it, ignoring the case
     *  where the device has no browser installed. */
    private fun openExternal(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            // No activity to handle it; nothing sensible to show.
        }
    }

    private fun downloadAndInstall(info: UpdateInfo) {
        clearPendingUpdate()
        Toast.makeText(this, "Downloading update…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                GitHubUpdater.download(this@MainActivity, info)
            }
            if (file != null) {
                GitHubUpdater.install(this@MainActivity, file)
            } else {
                Toast.makeText(
                    this@MainActivity,
                    "Download failed — check your connection",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        setContent {
            var monetOn by remember { mutableStateOf(Prefs.monet(this@MainActivity)) }
            var themeMode by remember { mutableStateOf(Prefs.themeMode(this@MainActivity)) }
            val systemDark = isSystemInDarkTheme()
            TftTheme(
                dynamic = monetOn,
                dark = when (themeMode) {
                    Prefs.THEME_LIGHT -> false
                    Prefs.THEME_SYSTEM -> systemDark
                    else -> true
                }
            ) {
                var data by remember { mutableStateOf<CompData?>(null) }
                var stats by remember { mutableStateOf<StatsData?>(null) }
                var augmentData by remember { mutableStateOf<AugmentTierData?>(null) }
                var doubleUp by remember { mutableStateOf<DoubleUpData?>(null) }
                var query by rememberSaveable { mutableStateOf("") }
                // Only the slug is saved across process death; the
                // (name, tier, slug) triple is re-derived from the
                // loaded tier list below.
                var selectedSlug by rememberSaveable { mutableStateOf<String?>(null) }
                var crashText by remember { mutableStateOf<String?>(null) }
                var showSettings by rememberSaveable { mutableStateOf(false) }
                // Bottom-navigation destination: 0 Comps, 1 Stats, 2 Info,
                // 3 Double Up (appended last so saved destinations keep
                // their meaning; shown second in the bar).
                // Settings stays header-launched, unchanged.
                var dest by rememberSaveable { mutableStateOf(0) }
                var syncing by remember { mutableStateOf(false) }
                var syncStatus by remember { mutableStateOf<String?>(null) }
                var compactOn by remember { mutableStateOf(Prefs.compactMode(this@MainActivity)) }
                var checkingUpdate by remember { mutableStateOf(false) }
                var updateStatus by remember { mutableStateOf<String?>(null) }
                var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
                var loadFailed by remember { mutableStateOf(false) }
                var favorites by remember { mutableStateOf(Prefs.favorites(this@MainActivity)) }
                var recents by remember { mutableStateOf(Prefs.recents(this@MainActivity)) }
                var showFavorites by remember { mutableStateOf(Prefs.showFavorites(this@MainActivity)) }
                var showRecents by remember { mutableStateOf(Prefs.showRecents(this@MainActivity)) }
                val scope = rememberCoroutineScope()
                // Hoisted above the when-branches so the tier list keeps its
                // scroll position while a guide is open (the branch switch
                // unmounts CompList, which used to reset the scroll to top).
                val mainListState = rememberLazyListState()

                // Cache-first loading, shared by the first launch and the
                // error screen's retry: the disk cache shows instantly; the
                // bundled asset is the immediate fallback when there is no
                // cache (a first install with no connection used to wait out
                // both network refresh timeouts before anything appeared);
                // the refresh then swaps in only on a real payload change.
                // loadFailed ends true only when nothing could be loaded, so
                // the UI can offer a retry instead of spinning forever.
                val reloadData: suspend () -> Unit = {
                    loadFailed = false
                    val autoSync = Prefs.autoSync(this@MainActivity)
                    // Parallel: the three datasets are independent, so
                    // their refresh timeouts overlap instead of stacking
                    // (3 x 8s sequential worst case before).
                    coroutineScope {
                        listOf(
                        async {
                            loadChain(
                                current = { data }, setValue = { data = it },
                                loadCached = { DataRepo.loadCached(this@MainActivity) },
                                loadBundled = { DataRepo.loadBundled(this@MainActivity) },
                                refresh = { DataRepo.refresh(this@MainActivity) },
                                autoSync = autoSync
                            )
                        },
                        async {
                            loadChain(
                                current = { stats }, setValue = { stats = it },
                                loadCached = { StatsRepo.loadCached(this@MainActivity) },
                                loadBundled = { StatsRepo.loadBundled(this@MainActivity) },
                                refresh = { StatsRepo.refresh(this@MainActivity) },
                                autoSync = autoSync
                            )
                        },
                        async {
                            loadChain(
                                current = { augmentData }, setValue = { augmentData = it },
                                loadCached = { AugmentRepo.loadCached(this@MainActivity) },
                                loadBundled = { AugmentRepo.loadBundled(this@MainActivity) },
                                refresh = { AugmentRepo.refresh(this@MainActivity) },
                                autoSync = autoSync
                            )
                        },
                        async {
                            // Optional dataset: failure leaves the
                            // Double Up destination disabled, never
                            // blocks the ranked menus (loadFailed
                            // keys on comp data only, as with stats).
                            loadChain(
                                current = { doubleUp }, setValue = { doubleUp = it },
                                loadCached = { DoubleUpRepo.loadCached(this@MainActivity) },
                                loadBundled = { DoubleUpRepo.loadBundled(this@MainActivity) },
                                refresh = { DoubleUpRepo.refresh(this@MainActivity) },
                                autoSync = autoSync
                            )
                        }
                        ).awaitAll()
                    }
                    loadFailed = data == null
                }

                LaunchedEffect(Unit) {
                    if (Prefs.autoFloat(this@MainActivity) &&
                        Settings.canDrawOverlays(this@MainActivity)
                    ) {
                        startOverlayService()
                        if (Prefs.hideOverlayInApp(this@MainActivity)) {
                            // The app is in the foreground right now;
                            // the tab appears when the app is left.
                            startService(
                                Intent(this@MainActivity, OverlayService::class.java)
                                    .setAction(OverlayService.ACTION_HIDE_TAB)
                            )
                        }
                    }
                    crashText = withContext(Dispatchers.IO) {
                        CrashLog.pending(this@MainActivity)
                    }
                    reloadData()
                    val upd = withContext(Dispatchers.IO) { GitHubUpdater.check() }
                    if (upd != null) updateInfo = upd
                }

                val ct = crashText
                if (ct != null) {
                    AlertDialog(
                        onDismissRequest = {
                            CrashLog.clear(this@MainActivity)
                            crashText = null
                        },
                        title = { Text("The app crashed last time") },
                        text = {
                            Text(
                                "Share the crash log and I'll fix it. " +
                                    "Nothing is sent unless you share it.\n\n" +
                                    ct.take(500),
                                fontSize = 12.sp
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                startActivity(
                                    Intent.createChooser(
                                        CrashLog.shareIntent(ct), "Share crash log"
                                    )
                                )
                                CrashLog.clear(this@MainActivity)
                                crashText = null
                            }) { Text("Share crash log") }
                        },
                        dismissButton = {
                            TextButton(onClick = {
                                CrashLog.clear(this@MainActivity)
                                crashText = null
                            }) { Text("Dismiss") }
                        }
                    )
                }

                val upd = updateInfo
                if (upd != null && crashText == null) {
                    AlertDialog(
                        onDismissRequest = { updateInfo = null },
                        title = { Text("Update Found (${upd.version})") },
                        text = {
                            Text(
                                upd.notes.ifEmpty { "A new version is available." },
                                fontSize = 12.5.sp,
                                modifier = Modifier.heightIn(max = 300.dp)
                                    .verticalScroll(rememberScrollState())
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                updateInfo = null
                                if (GitHubUpdater.canInstall(this@MainActivity)) {
                                    downloadAndInstall(upd)
                                } else {
                                    pendingUpdate = upd
                                    persistPendingUpdate(upd)
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Allow 'Install unknown apps' for TFT Comps, then come back",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    startActivity(
                                        GitHubUpdater.unknownSourcesIntent(this@MainActivity)
                                    )
                                }
                            }) { Text("Update now") }
                        },
                        dismissButton = {
                            TextButton(onClick = { updateInfo = null }) {
                                Text("Later")
                            }
                        }
                    )
                }

                val d = data
                // resolve(), not a tiers-only search: sub-comp
                // variants aren't in the tier list by design, and
                // a tiers-only lookup sent Sub Comp taps (and
                // process-death restores of a variant) back to
                // the list instead of opening the variant guide.
                val sel = selectedSlug?.let { slug -> d?.resolve(slug) }
                // Scaffold owns the bottom bar placement (a hand-rolled
                // Column+weight wrapper measured wrong against the comp
                // list's full-size LazyColumn, throwing the bar to the top).
                Scaffold(
                    bottomBar = {
                        // Top-level destinations only: hidden while a guide
                        // is open or Settings (gear-launched) is showing.
                        if (d != null && sel == null && !showSettings) {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = dest == 0,
                                    onClick = { dest = 0 },
                                    icon = { Icon(Icons.Filled.Home, "Comps") },
                                    label = { Text("Comps") }
                                )
                                NavigationBarItem(
                                    selected = dest == 3,
                                    onClick = { if (doubleUp != null) dest = 3 },
                                    enabled = doubleUp != null,
                                    icon = { Icon(Icons.Filled.People, "Double Up") },
                                    label = { Text("Double Up") }
                                )
                                NavigationBarItem(
                                    selected = dest == 1,
                                    onClick = { if (stats != null) dest = 1 },
                                    enabled = stats != null,
                                    icon = { Icon(AppIcons.BarChart, "Stats") },
                                    label = { Text("Stats") }
                                )
                                NavigationBarItem(
                                    selected = dest == 2,
                                    onClick = { dest = 2 },
                                    icon = { Icon(Icons.Filled.Info, "Info") },
                                    label = { Text("Info") }
                                )
                            }
                        }
                    }
                ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                when {
                    d == null -> Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center
                    ) {
                        if (loadFailed) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(32.dp)
                            ) {
                                Text(
                                    "Couldn't load comp data",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    "The bundled data could not be read and no network copy was available. Check your connection, then try again.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.size(16.dp))
                                Button(onClick = { scope.launch { reloadData() } }) {
                                    Text("Try again")
                                }
                            }
                        } else {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    sel != null -> {
                        BackHandler { selectedSlug = null }
                        GuideScreen(
                            d, sel.first, sel.second, sel.third,
                            favorite = sel.third in favorites,
                            onToggleFavorite = {
                                favorites = Prefs.toggleFavorite(this@MainActivity, sel.third)
                            },
                            onOpenComp = { n, t, s ->
                                recents = Prefs.recordRecent(this@MainActivity, s)
                                selectedSlug = s
                            },
                            onCopy = { copyCode(it) },
                            stats = stats,
                            augmentData = augmentData
                        )
                    }
                    dest == 1 && stats != null -> {
                        BackHandler { dest = 0 }
                        // Local copy: stats is a mutable state var, so
                        // the null check above does not smart-cast and
                        // stats!! could crash if it cleared mid-frame.
                        stats?.let { StatsScreen(it) }
                    }
                    dest == 2 -> {
                        BackHandler { dest = 0 }
                        InfoScreen()
                    }
                    dest == 3 && doubleUp != null -> {
                        BackHandler { dest = 0 }
                        doubleUp?.let { DoubleUpScreen(it) { code -> copyCode(code) } }
                    }
                    showSettings -> {
                        BackHandler { showSettings = false }
                        SettingsScreen(
                            d,
                            stats = stats,
                            monet = monetOn,
                            onMonetChange = {
                                monetOn = it
                                Prefs.set(this@MainActivity, Prefs.MONET, it)
                            },
                            compact = compactOn,
                            onCompactChange = {
                                compactOn = it
                                Prefs.set(this@MainActivity, Prefs.COMPACT_MODE, it)
                            },
                            showFavorites = showFavorites,
                            onShowFavoritesChange = {
                                showFavorites = it
                                Prefs.set(this@MainActivity, Prefs.SHOW_FAVORITES, it)
                            },
                            showRecents = showRecents,
                            onShowRecentsChange = {
                                showRecents = it
                                Prefs.set(this@MainActivity, Prefs.SHOW_RECENTS, it)
                            },
                            themeMode = themeMode,
                            onThemeModeChange = {
                                themeMode = it
                                Prefs.setThemeMode(this@MainActivity, it)
                            },
                            syncing = syncing,
                            syncStatus = syncStatus,
                            onSyncNow = {
                                scope.launch {
                                    syncing = true
                                    val r = withContext(Dispatchers.IO) {
                                        DataRepo.refresh(this@MainActivity)
                                    }
                                    if (r is RefreshResult.Updated) data = r.data
                                    val rs = withContext(Dispatchers.IO) {
                                        StatsRepo.refresh(this@MainActivity)
                                    }
                                    if (rs is RefreshResult.Updated) stats = rs.data
                                    val ra = withContext(Dispatchers.IO) {
                                        AugmentRepo.refresh(this@MainActivity)
                                    }
                                    if (ra is RefreshResult.Updated) augmentData = ra.data
                                    val rl = withContext(Dispatchers.IO) {
                                        LbbRepo.refresh(this@MainActivity)
                                    }
                                    val rd = withContext(Dispatchers.IO) {
                                        DoubleUpRepo.refresh(this@MainActivity)
                                    }
                                    if (rd is RefreshResult.Updated) doubleUp = rd.data
                                    val compLine = when (r) {
                                        is RefreshResult.Updated ->
                                            "Comp data updated — ${r.data.guides.size} guides · Patch ${r.data.patch}"
                                        RefreshResult.UpToDate -> "Comp data up to date"
                                        RefreshResult.Failed -> "Comp data failed — keeping current data, will retry next sync"
                                    }
                                    val statsLine = when (rs) {
                                        is RefreshResult.Updated ->
                                            "Stats updated — ${rs.data.units.size} units · Patch ${rs.data.patch}"
                                        RefreshResult.UpToDate -> "Stats up to date"
                                        RefreshResult.Failed -> "Stats failed — keeping current data, will retry next sync"
                                    }
                                    val augLine = when (ra) {
                                        is RefreshResult.Updated ->
                                            "Augments updated — ${ra.data.augments.size} augments · Patch ${ra.data.patch}"
                                        RefreshResult.UpToDate -> "Augments up to date"
                                        RefreshResult.Failed -> "Augments failed — keeping current data, will retry next sync"
                                    }
                                    val lbbLine = when (rl) {
                                        is RefreshResult.Updated ->
                                            "Info tables updated · Patch ${rl.data.patch}"
                                        RefreshResult.UpToDate -> "Info tables up to date"
                                        RefreshResult.Failed -> "Info tables failed — keeping current data, will retry next sync"
                                    }
                                    val duLine = when (rd) {
                                        is RefreshResult.Updated ->
                                            "Double Up updated — ${rd.data.comps.size} comps · Patch ${rd.data.patch}"
                                        RefreshResult.UpToDate -> "Double Up up to date"
                                        RefreshResult.Failed -> "Double Up failed — keeping current data, will retry next sync"
                                    }
                                    syncStatus = "$compLine\n$statsLine\n$augLine\n$lbbLine\n$duLine"
                                    syncing = false
                                }
                            },
                            onClearCache = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        // Through RemoteCache.clear so deletes
                                        // serialize against in-flight refreshes.
                                        listOf(
                                            "cache_data.json" to "cache_data.etag",
                                            "cache_stats.json" to "cache_stats.etag",
                                            "cache_augments.json" to "cache_augments.etag",
                                            "cache_lbb.json" to "cache_lbb.etag",
                                            "cache_doubleup.json" to "cache_doubleup.etag"
                                        ).forEach { (cache, etag) ->
                                            RemoteCache.clear(this@MainActivity, cache, etag)
                                        }
                                        // Drop the in-memory Info payload too;
                                        // otherwise the Odds/Trait tabs keep
                                        // showing what was just cleared.
                                        LbbRepo.clearMemory()
                                    }
                                    val bundled = withContext(Dispatchers.IO) {
                                        DataRepo.loadBundled(this@MainActivity)
                                    }
                                    if (bundled != null) data = bundled
                                    val bundledStats = withContext(Dispatchers.IO) {
                                        StatsRepo.loadBundled(this@MainActivity)
                                    }
                                    if (bundledStats != null) stats = bundledStats
                                    val bundledAug = withContext(Dispatchers.IO) {
                                        AugmentRepo.loadBundled(this@MainActivity)
                                    }
                                    if (bundledAug != null) augmentData = bundledAug
                                    val bundledDu = withContext(Dispatchers.IO) {
                                        DoubleUpRepo.loadBundled(this@MainActivity)
                                    }
                                    if (bundledDu != null) doubleUp = bundledDu
                                    val r = withContext(Dispatchers.IO) {
                                        DataRepo.refresh(this@MainActivity)
                                    }
                                    if (r is RefreshResult.Updated) data = r.data
                                    val rs = withContext(Dispatchers.IO) {
                                        StatsRepo.refresh(this@MainActivity)
                                    }
                                    if (rs is RefreshResult.Updated) stats = rs.data
                                    val ra = withContext(Dispatchers.IO) {
                                        AugmentRepo.refresh(this@MainActivity)
                                    }
                                    if (ra is RefreshResult.Updated) augmentData = ra.data
                                    syncStatus = "Cache cleared — data reloaded clean"
                                    Toast.makeText(
                                        this@MainActivity, "Cache cleared",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            checkingUpdate = checkingUpdate,
                            updateStatus = updateStatus,
                            onCheckUpdate = {
                                scope.launch {
                                    checkingUpdate = true
                                    val status = withContext(Dispatchers.IO) {
                                        GitHubUpdater.checkStatus()
                                    }
                                    when (status) {
                                        is GitHubUpdater.CheckStatus.Found -> {
                                            updateStatus = "Update ${status.info.version} available"
                                            updateInfo = status.info
                                        }
                                        GitHubUpdater.CheckStatus.Latest ->
                                            updateStatus =
                                                "You're on the latest version (${BuildConfig.VERSION_NAME})"
                                        is GitHubUpdater.CheckStatus.Failed ->
                                            updateStatus =
                                                "Couldn't check for updates (${status.reason}) — try again later"
                                    }
                                    checkingUpdate = false
                                }
                            },
                            onBack = { showSettings = false }
                        )
                    }
                    else -> CompList(
                        d, query,
                        onQuery = { newQuery ->
                            if (newQuery != query) {
                                query = newQuery
                                // A deliberate filter change restarts the
                                // list at the top; back navigation doesn't
                                // touch the query, so it keeps its place.
                                scope.launch { mainListState.scrollToItem(0) }
                            }
                        },
                        listState = mainListState,
                        onOpen = { n, t, s ->
                            recents = Prefs.recordRecent(this@MainActivity, s)
                            selectedSlug = s
                        },
                        favorites = favorites,
                        recents = recents,
                        onToggleFavorite = { slug ->
                            favorites = Prefs.toggleFavorite(this@MainActivity, slug)
                        },
                        showFavorites = showFavorites,
                        showRecents = showRecents,
                        onOpenExternal = { slug ->
                            openExternal(
                                "https://tftacademy.com/tierlist/comps/" + Uri.encode(slug)
                            )
                        },
                        overlay = false,
                        compact = compactOn,
                        header = {
                            Row(
                                Modifier.background(MaterialTheme.colorScheme.background)
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "TFT Comps", fontSize = 19.sp, fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${SetConfig.LABEL} · Patch ${d.patch}",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                // Float (the signature feature) stays a header
                                // action pill; Stats/Info moved to the bottom bar,
                                // Settings stays on the gear below, unchanged.
                                Box(
                                    Modifier.clip(RoundedCornerShape(50.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .clickable { toggleOverlay() }
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            AppIcons.Pip, "Floating mode",
                                            Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            "Float", fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                                Spacer(Modifier.size(4.dp))
                                Box(
                                    Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                                        .clickable { showSettings = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Settings, "Settings",
                                        Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    )
                }
                }
                }
            }
        }
    }

    private fun copyCode(text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("team code", text))
        Toast.makeText(this, "Team code copied", Toast.LENGTH_SHORT).show()
    }

    private fun startOverlayService() {
        val svc = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(svc)
        } else {
            startService(svc)
        }
    }

    /** Starts the floating overlay, or sends the user to grant the permission first. */
    private fun toggleOverlay() {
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
        Toast.makeText(
            this,
            "Floating mode on — look for the tab at the edge of your screen",
            Toast.LENGTH_LONG
        ).show()
        // Start the overlay DOCKED (edge tab showing, panel tucked
        // away) while this activity is still in the foreground —
        // Android 12+/HyperOS refuse foreground-service starts from
        // the background — then close the app so the user lands back
        // on their game with the sidebar tab at the edge. The service
        // is an independent foreground service (START_STICKY), so it
        // stays alive after finish(). onStop() still sends
        // ACTION_SHOW_TAB when "Hide overlay while app is open" is
        // on; it lands on the same end state, so no race.
        val svc = Intent(this, OverlayService::class.java)
            .setAction(OverlayService.ACTION_SHOW_SIDEBAR)
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(svc)
        } else {
            startService(svc)
        }
        finish()
    }
}
