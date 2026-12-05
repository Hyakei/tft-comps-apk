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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
            TftTheme(dynamic = monetOn) {
                var data by remember { mutableStateOf<CompData?>(null) }
                var stats by remember { mutableStateOf<StatsData?>(null) }
                var query by remember { mutableStateOf("") }
                var selected by remember { mutableStateOf<Triple<String, String, String>?>(null) }
                var crashText by remember { mutableStateOf<String?>(null) }
                var showSettings by remember { mutableStateOf(false) }
                var showStats by remember { mutableStateOf(false) }
                var syncing by remember { mutableStateOf(false) }
                var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
                val scope = rememberCoroutineScope()
                // Hoisted above the when-branches so the tier list keeps its
                // scroll position while a guide is open (the branch switch
                // unmounts CompList, which used to reset the scroll to top).
                val mainListState = rememberLazyListState()

                LaunchedEffect(Unit) {
                    if (Prefs.autoFloat(this@MainActivity) &&
                        Settings.canDrawOverlays(this@MainActivity)
                    ) {
                        startOverlayService()
                    }
                    crashText = withContext(Dispatchers.IO) {
                        CrashLog.pending(this@MainActivity)
                    }
                    // Cache-first loading: the last server payload is
                    // kept on disk and shown instantly, so a launch no
                    // longer flashes the bundled (stale) tier list
                    // before the sync lands. The refresh swaps data in
                    // only when the payload actually changed, and the
                    // bundled asset is the last-resort fallback for a
                    // first install with no cache and no connection.
                    val cached = withContext(Dispatchers.IO) {
                        DataRepo.loadCached(this@MainActivity)
                    }
                    if (data == null) data = cached
                    val cachedStats = withContext(Dispatchers.IO) {
                        StatsRepo.loadCached(this@MainActivity)
                    }
                    if (stats == null) stats = cachedStats
                    if (Prefs.autoSync(this@MainActivity)) {
                        val r = withContext(Dispatchers.IO) {
                            DataRepo.refresh(this@MainActivity)
                        }
                        if (r is RefreshResult.Updated) data = r.data
                        val rs = withContext(Dispatchers.IO) {
                            StatsRepo.refresh(this@MainActivity)
                        }
                        if (rs is RefreshResult.Updated) stats = rs.data
                    }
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
                            }) { Text("Update Sekarang") }
                        },
                        dismissButton = {
                            TextButton(onClick = { updateInfo = null }) {
                                Text("Nanti")
                            }
                        }
                    )
                }

                val d = data
                val sel = selected
                when {
                    d == null -> Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    sel != null -> {
                        BackHandler { selected = null }
                        GuideScreen(
                            d, sel.first, sel.second, sel.third,
                            onOpenComp = { n, t, s -> selected = Triple(n, t, s) },
                            onCopy = { copyCode(it) },
                            stats = stats
                        )
                    }
                    showStats && stats != null -> {
                        BackHandler { showStats = false }
                        StatsScreen(stats!!) { showStats = false }
                    }
                    showSettings -> {
                        BackHandler { showSettings = false }
                        SettingsScreen(
                            d,
                            monet = monetOn,
                            onMonetChange = {
                                monetOn = it
                                Prefs.set(this@MainActivity, Prefs.MONET, it)
                            },
                            syncing = syncing,
                            onSyncNow = {
                                scope.launch {
                                    syncing = true
                                    val r = withContext(Dispatchers.IO) {
                                        DataRepo.refresh(this@MainActivity)
                                    }
                                    when (r) {
                                        is RefreshResult.Updated -> {
                                            data = r.data
                                            Toast.makeText(
                                                this@MainActivity, "Comp data updated",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        RefreshResult.UpToDate -> Toast.makeText(
                                            this@MainActivity, "Already up to date",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        RefreshResult.Failed -> Toast.makeText(
                                            this@MainActivity,
                                            "Sync failed — check your connection",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                    syncing = false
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
                        onOpen = { n, t, s -> selected = Triple(n, t, s) },
                        onOpenExternal = { slug ->
                            startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://tftacademy.com/tierlist/comps/$slug")
                                )
                            )
                        },
                        overlay = false,
                        header = {
                            Row(
                                Modifier.background(MaterialTheme.colorScheme.background)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "TFT Comps", fontSize = 19.sp, fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        "Set 19 · Patch ${d.patch}",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box(
                                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                        .clickable { showSettings = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.Settings, "Settings",
                                        Modifier.size(19.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.size(8.dp))
                                Box(
                                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                        .clickable { if (stats != null) showStats = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        AppIcons.BarChart, "Stats",
                                        Modifier.size(19.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.size(8.dp))
                                Box(
                                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                        .clickable { toggleOverlay() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        AppIcons.Pip, "Floating mode",
                                        Modifier.size(19.dp),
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
        startOverlayService()
        Toast.makeText(
            this,
            "Floating mode on — look for the tab at the edge of your screen",
            Toast.LENGTH_LONG
        ).show()
    }
}
