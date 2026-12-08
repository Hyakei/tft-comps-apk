package com.tftcomps.app.data

import com.tftcomps.app.ui.LocalAccentGold
import com.tftcomps.app.ui.AppIcons
import com.tftcomps.app.util.CrashLog

import android.content.Context
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** User preferences, stored in SharedPreferences ("settings"). */
object Prefs {
    private const val FILE = "settings"
    const val AUTO_FLOAT = "auto_float"
    const val MONET = "monet"
    const val BOARD_NAMES = "board_names"
    const val AUTO_SYNC = "auto_sync"
    const val OVERLAY_OPACITY = "overlay_opacity"
    const val HIDE_OVERLAY_IN_APP = "hide_overlay_in_app"
    const val COMPACT_MODE = "compact_mode"

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun get(ctx: Context, key: String, def: Boolean): Boolean =
        try {
            sp(ctx).getBoolean(key, def)
        } catch (e: ClassCastException) {
            def
        }

    fun set(ctx: Context, key: String, value: Boolean) {
        sp(ctx).edit().putBoolean(key, value).apply()
    }

    fun setString(ctx: Context, key: String, value: String) {
        sp(ctx).edit().putString(key, value).apply()
    }

    fun getString(ctx: Context, key: String, def: String = ""): String =
        try {
            sp(ctx).getString(key, def) ?: def
        } catch (e: ClassCastException) {
            def
        }

    fun autoFloat(ctx: Context) = get(ctx, AUTO_FLOAT, false)
    fun monet(ctx: Context) = get(ctx, MONET, true)
    fun boardNames(ctx: Context) = get(ctx, BOARD_NAMES, false)
    fun autoSync(ctx: Context) = get(ctx, AUTO_SYNC, true)
    fun hideOverlayInApp(ctx: Context) = get(ctx, HIDE_OVERLAY_IN_APP, false)
    fun compactMode(ctx: Context) = get(ctx, COMPACT_MODE, false)

    /** Floating panel opacity, 70%–100% (default fully opaque). */
    fun overlayOpacity(ctx: Context): Float =
        try {
            sp(ctx).getFloat(OVERLAY_OPACITY, 1.0f)
        } catch (e: ClassCastException) {
            1.0f
        }.coerceIn(0.7f, 1.0f)

    fun setOverlayOpacity(ctx: Context, value: Float) {
        sp(ctx).edit().putFloat(OVERLAY_OPACITY, value.coerceIn(0.7f, 1.0f)).apply()
    }

    const val PENDING_UPDATE_VERSION = "pending_update_version"
    const val PENDING_UPDATE_URL = "pending_update_url"
    const val PENDING_UPDATE_DIGEST = "pending_update_digest"

    const val FAVORITES = "favorites"
    const val RECENT_COMPS = "recent_comps"

    /** Favorite comp slugs (unordered; display order follows the tier list). */
    private val SLUG_RE = Regex("[A-Za-z0-9_-]+")

    fun favorites(ctx: Context): Set<String> = try {
        sp(ctx).getString(FAVORITES, null)
            ?.split(',')?.filter { SLUG_RE.matches(it) }?.toSet() ?: emptySet()
    } catch (e: ClassCastException) {
        emptySet()
    }

    fun toggleFavorite(ctx: Context, slug: String): Set<String> {
        if (!SLUG_RE.matches(slug)) return favorites(ctx)
        val cur = favorites(ctx).toMutableSet()
        if (!cur.add(slug)) cur.remove(slug)
        sp(ctx).edit().putString(FAVORITES, cur.joinToString(",")).apply()
        return cur
    }

    /** Recently opened comp slugs, most recent first, capped at 3. */
    fun recents(ctx: Context): List<String> = try {
        sp(ctx).getString(RECENT_COMPS, null)
            ?.split(',')?.filter { SLUG_RE.matches(it) } ?: emptyList()
    } catch (e: ClassCastException) {
        emptyList()
    }

    fun recordRecent(ctx: Context, slug: String): List<String> {
        if (!SLUG_RE.matches(slug)) return recents(ctx)
        val next = (listOf(slug) + recents(ctx).filter { it != slug }).take(3)
        sp(ctx).edit().putString(RECENT_COMPS, next.joinToString(",")).apply()
        return next
    }

    const val SHOW_FAVORITES = "show_favorites"
    const val SHOW_RECENTS = "show_recents"

    /** Whether the pinned Favorites section shows at the list top. */
    fun showFavorites(ctx: Context) = get(ctx, SHOW_FAVORITES, true)

    /** Whether the pinned Recent section shows at the list top. */
    fun showRecents(ctx: Context) = get(ctx, SHOW_RECENTS, true)

    const val THEME_MODE = "theme_mode"
    const val THEME_DARK = "dark"
    const val THEME_LIGHT = "light"
    const val THEME_SYSTEM = "system"

    /** App theme: "dark" (default), "light", or "system" (follow OS). */
    fun themeMode(ctx: Context): String = try {
        when (val v = sp(ctx).getString(THEME_MODE, THEME_DARK)) {
            THEME_DARK, THEME_LIGHT, THEME_SYSTEM -> v
            else -> THEME_DARK
        }
    } catch (e: ClassCastException) {
        THEME_DARK
    }

    fun setThemeMode(ctx: Context, mode: String) {
        sp(ctx).edit().putString(THEME_MODE, mode).apply()
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = LocalAccentGold.current,
        modifier = Modifier.padding(top = 22.dp, bottom = 8.dp, start = 4.dp)
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 4.dp),
        content = content
    )
}

@Composable
private fun CardDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
}

@Composable
private fun SettingToggle(
    title: String, desc: String, checked: Boolean, onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            Text(
                desc, fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Tonal pill used for the Reset / Sync / Clear / Check / View actions. */
@Composable
private fun ActionPill(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(CircleShape)
            .background(
                MaterialTheme.colorScheme.primaryContainer
                    .copy(alpha = if (enabled) 1f else 0.45f)
            )
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
                .copy(alpha = if (enabled) 1f else 0.6f)
        )
    }
}

@Composable
private fun SettingAction(
    title: String, desc: String, action: String,
    enabled: Boolean = true, status: String? = null, onClick: () -> Unit
) {
    // Title + pill on one row, description at full width underneath —
    // the pill never squeezes the text into an orphan-word wrap.
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            ActionPill(action, enabled, onClick)
        }
        Text(
            desc, fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 3.dp, end = 8.dp)
        )
        if (status != null) {
            Text(
                status, fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp, end = 8.dp)
            )
        }
    }
}

@Composable
private fun SettingSlider(
    title: String, desc: String, value: Float, onChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "${(value * 100).roundToInt()}%", fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            desc, fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 3.dp)
        )
        Slider(
            value = value, onValueChange = onChange,
            valueRange = 0.7f..1.0f,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AboutLink(icon: ImageVector, label: String, note: String?, url: String) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: ActivityNotFoundException) {
                // No app can handle this link; ignore.
            }
        }.padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon, null, Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(14.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
            Text(label, fontSize = 15.5.sp, color = MaterialTheme.colorScheme.onSurface)
            if (note != null) {
                Text(
                    " · $note", fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Icon(
            AppIcons.Chevron, null, Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun SettingsScreen(
    data: CompData,
    stats: StatsData?,
    monet: Boolean,
    onMonetChange: (Boolean) -> Unit,
    compact: Boolean,
    onCompactChange: (Boolean) -> Unit,
    showFavorites: Boolean = true,
    onShowFavoritesChange: (Boolean) -> Unit = {},
    showRecents: Boolean = true,
    onShowRecentsChange: (Boolean) -> Unit = {},
    themeMode: String = Prefs.THEME_DARK,
    onThemeModeChange: (String) -> Unit = {},
    syncing: Boolean,
    syncStatus: String?,
    onSyncNow: () -> Unit,
    onClearCache: () -> Unit,
    checkingUpdate: Boolean,
    updateStatus: String?,
    onCheckUpdate: () -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    var autoFloat by remember { mutableStateOf(Prefs.autoFloat(ctx)) }
    var boardNames by remember { mutableStateOf(Prefs.boardNames(ctx)) }
    var autoSync by remember { mutableStateOf(Prefs.autoSync(ctx)) }
    var hideInApp by remember { mutableStateOf(Prefs.hideOverlayInApp(ctx)) }
    var opacity by remember { mutableStateOf(Prefs.overlayOpacity(ctx)) }
    var crashShown by remember { mutableStateOf<String?>(null) }

    val ct = crashShown
    if (ct != null) {
        AlertDialog(
            onDismissRequest = { crashShown = null },
            title = { Text("Crash log") },
            text = {
                Text(ct.take(2000), fontSize = 11.sp)
            },
            confirmButton = {
                TextButton(onClick = {
                    ctx.startActivity(
                        Intent.createChooser(CrashLog.shareIntent(ct), "Share crash log")
                    )
                    crashShown = null
                }) { Text("Share") }
            },
            dismissButton = {
                TextButton(onClick = {
                    CrashLog.clear(ctx)
                    crashShown = null
                    Toast.makeText(ctx, "Crash log deleted", Toast.LENGTH_SHORT).show()
                }) { Text("Delete") }
            }
        )
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹", fontSize = 26.sp, color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.clickable { onBack() }.padding(end = 10.dp)
            )
            Text(
                "Settings", fontSize = 19.sp, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        SettingsCard("Floating panel") {
            SettingAction(
                "Panel sizes",
                "List and guide panel sizes you set with the resize grip",
                "Reset"
            ) {
                val sp = ctx.getSharedPreferences("overlay", Context.MODE_PRIVATE)
                val ed = sp.edit()
                sp.all.keys
                    .filter { it.startsWith("w_") || it.startsWith("h_") }
                    .forEach { ed.remove(it) }
                ed.apply()
                Toast.makeText(ctx, "Panel sizes reset to default", Toast.LENGTH_SHORT).show()
            }
            CardDivider()
            SettingAction(
                "Floating position",
                "Where the floating tab and mini bar sit on screen",
                "Reset"
            ) {
                ctx.getSharedPreferences("overlay", Context.MODE_PRIVATE)
                    .edit().remove("tab_left").remove("tab_y")
                    .remove("mini_x").remove("mini_y").apply()
                Toast.makeText(ctx, "Floating position reset to default", Toast.LENGTH_SHORT).show()
            }
            CardDivider()
            SettingSlider(
                "Overlay opacity",
                "How see-through the floating panel is over your game",
                opacity
            ) {
                opacity = it
                Prefs.setOverlayOpacity(ctx, it)
            }
            CardDivider()
            SettingToggle(
                "Hide overlay while app is open",
                "Hide the floating tab while you're in TFT Comps; it comes back when you leave the app",
                hideInApp
            ) {
                hideInApp = it
                Prefs.set(ctx, Prefs.HIDE_OVERLAY_IN_APP, it)
            }
            CardDivider()
            SettingToggle(
                "Auto-start floating",
                "Show the floating tab automatically when the app opens",
                autoFloat
            ) {
                autoFloat = it
                Prefs.set(ctx, Prefs.AUTO_FLOAT, it)
            }
        }

        SettingsCard("Appearance & Stats") {
            SettingToggle(
                "Wallpaper colors",
                "Tint the app with your wallpaper's colors (Monet). Off uses the fixed dark theme",
                monet
            ) { onMonetChange(it) }
            CardDivider()
            SettingToggle(
                "Board names by default",
                "Show champion names on the positioning board without flipping the switch each time",
                boardNames
            ) {
                boardNames = it
                Prefs.set(ctx, Prefs.BOARD_NAMES, it)
            }
            CardDivider()
            SettingToggle(
                "Compact mode",
                "Tighter row spacing in the comp list, stats tables, and floating panel",
                compact
            ) { onCompactChange(it) }
            CardDivider()
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(
                    "App theme", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Dark is the default. System follows your phone's dark mode setting.",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 10.dp)
                ) {
                    listOf(
                        Prefs.THEME_DARK to "Dark",
                        Prefs.THEME_LIGHT to "Light",
                        Prefs.THEME_SYSTEM to "System"
                    ).forEach { (mode, label) ->
                        val selected = themeMode == mode
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable { onThemeModeChange(mode) }
                                .padding(horizontal = 16.dp, vertical = 7.dp)
                        ) {
                            Text(
                                label, fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        SettingsCard("Favorites & Recent") {
            SettingToggle(
                "Show favorites",
                "Pin your starred comps at the top of the list and floating panel",
                showFavorites
            ) { onShowFavoritesChange(it) }
            CardDivider()
            SettingToggle(
                "Show recent comps",
                "Pin the last 3 comps you opened at the top of the list and floating panel",
                showRecents
            ) { onShowRecentsChange(it) }
        }

        SettingsCard("Data & Updates") {
            SettingToggle(
                "Auto-sync on launch",
                "Check for updated comp and stats data every time the app opens",
                autoSync
            ) {
                autoSync = it
                Prefs.set(ctx, Prefs.AUTO_SYNC, it)
            }
            CardDivider()
            SettingAction(
                "Sync now",
                "Set 19 · Patch ${data.patch} · ${data.guides.size} guides · " +
                    "${data.tiers.sumOf { t -> t.second.size }} comps in the list" +
                    (if (stats != null) " · ${stats.units.size} units with stats" else ""),
                if (syncing) "Syncing…" else "Sync",
                enabled = !syncing,
                status = syncStatus
            ) { onSyncNow() }
            CardDivider()
            SettingAction(
                "Clear cache",
                "Delete the downloaded comp/stats data and reload it clean — fixes a stuck or stale tier list",
                "Clear"
            ) { onClearCache() }
            CardDivider()
            SettingAction(
                "Check for updates",
                "Look for a newer TFT Comps release on GitHub",
                if (checkingUpdate) "Checking…" else "Check",
                enabled = !checkingUpdate,
                status = updateStatus
            ) { onCheckUpdate() }
        }

        SettingsCard("Troubleshooting") {
            SettingAction(
                "Crash log",
                "The saved report from the last crash, if there is one",
                "View"
            ) {
                val text = CrashLog.pending(ctx)
                if (text == null) {
                    Toast.makeText(ctx, "No crash log saved", Toast.LENGTH_SHORT).show()
                } else {
                    crashShown = text
                }
            }
        }

        // ----- About: app-info style (name + version header,
        // official-links card, comp-data card), same card chrome -----
        val version = remember {
            try {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
            } catch (e: Exception) {
                "?"
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            "TFT Comps", fontSize = 24.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            "Version $version", fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "Official links", fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 18.dp, bottom = 8.dp, start = 4.dp)
        )
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            AboutLink(
                AppIcons.Code, "GitHub", null,
                "https://github.com/Hyakei/tft-comps-apk"
            )
            HorizontalDivider(
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
            AboutLink(
                AppIcons.Globe, "TFT Academy", "comp data",
                "https://tftacademy.com"
            )
            HorizontalDivider(
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
            AboutLink(
                AppIcons.Globe, "Mobalytics", "unlock data",
                "https://mobalytics.gg/tft"
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 16.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                .padding(16.dp)
        ) {
            Text(
                "Comp data", fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Set 19 · Patch ${data.patch}", fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 4.dp)
            )
            HorizontalDivider(
                Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            )
            Text(
                "${data.guides.size} guides · " +
                    "${data.tiers.sumOf { t -> t.second.size }} comps",
                fontSize = 14.5.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
