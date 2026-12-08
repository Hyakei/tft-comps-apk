package com.tftcomps.app

import com.tftcomps.app.data.*
import com.tftcomps.app.service.OverlayService
import com.tftcomps.app.ui.*
import com.tftcomps.app.ui.guide.*
import com.tftcomps.app.ui.stats.*
import com.tftcomps.app.util.*

import android.content.ClipData
import android.content.ClipboardManager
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    /** Update waiting on the user granting "install unknown apps". */
    private var pendingUpdate: UpdateInfo? = null

    override fun onResume() {
        super.onResume()
        val pending = pendingUpdate
        if (pending != null && GitHubUpdater.canInstall(this)) {
            pendingUpdate = null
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

    private fun downloadAndInstall(info: UpdateInfo) {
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
                var query by remember { mutableStateOf("") }
                var selected by remember { mutableStateOf<Triple<String, String, String>?>(null) }
                var crashText by remember { mutableStateOf<String?>(null) }
                var showSettings by remember { mutableStateOf(false) }
                // Bottom-navigation destination: 0 Comps, 1 Stats, 2 Info.
                // Settings stays header-launched, unchanged.
                var dest by remember { mutableStateOf(0) }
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
                    val cached = withContext(Dispatchers.IO) {
                        DataRepo.loadCached(this@MainActivity)
                    }
                    if (data == null) data = cached
                    val cachedStats = withContext(Dispatchers.IO) {
                        StatsRepo.loadCached(this@MainActivity)
                    }
                    if (stats == null) stats = cachedStats
                    val cachedAug = withContext(Dispatchers.IO) {
                        AugmentRepo.loadCached(this@MainActivity)
                    }
                    if (augmentData == null) augmentData = cachedAug
                    if (data == null) {
                        val bundled = withContext(Dispatchers.IO) {
                            DataRepo.loadBundled(this@MainActivity)
                        }
                        if (data == null) data = bundled
                    }
                    if (stats == null) {
                        val bundledStats = withContext(Dispatchers.IO) {
                            StatsRepo.loadBundled(this@MainActivity)
                        }
                        if (stats == null) stats = bundledStats
                    }
                    if (augmentData == null) {
                        val bundledAug = withContext(Dispatchers.IO) {
                            AugmentRepo.loadBundled(this@MainActivity)
                        }
                        if (augmentData == null) augmentData = bundledAug
                    }
                    if (Prefs.autoSync(this@MainActivity)) {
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
                val sel = selected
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
                        BackHandler { selected = null }
                        GuideScreen(
                            d, sel.first, sel.second, sel.third,
                            favorite = sel.third in favorites,
                            onToggleFavorite = {
                                favorites = Prefs.toggleFavorite(this@MainActivity, sel.third)
                            },
                            onOpenComp = { n, t, s ->
                                recents = Prefs.recordRecent(this@MainActivity, s)
                                selected = Triple(n, t, s)
                            },
                            onCopy = { copyCode(it) },
                            stats = stats,
                            augmentData = augmentData
                        )
                    }
                    dest == 1 && stats != null -> {
                        BackHandler { dest = 0 }
                        StatsScreen(stats!!)
                    }
                    dest == 2 -> {
                        BackHandler { dest = 0 }
                        InfoScreen()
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
                                    syncStatus = "$compLine\n$statsLine\n$augLine\n$lbbLine"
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
                                            "cache_lbb.json" to "cache_lbb.etag"
                                        ).forEach { (cache, etag) ->
                                            RemoteCache.clear(this@MainActivity, cache, etag)
                                        }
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
                            selected = Triple(n, t, s)
                        },
                        favorites = favorites,
                        recents = recents,
                        onToggleFavorite = { slug ->
                            favorites = Prefs.toggleFavorite(this@MainActivity, slug)
                        },
                        showFavorites = showFavorites,
                        showRecents = showRecents,
                        onOpenExternal = { slug ->
                            startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://tftacademy.com/tierlist/comps/$slug")
                                )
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
                                        "Set 19 · Patch ${d.patch}",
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
