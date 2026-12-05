package com.tftcomps.app.data

import com.tftcomps.app.ui.AccentGold
import com.tftcomps.app.ui.AppIcons
import com.tftcomps.app.util.CrashLog

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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

/** User preferences, stored in SharedPreferences ("settings"). */
object Prefs {
    private const val FILE = "settings"
    const val AUTO_FLOAT = "auto_float"
    const val MONET = "monet"
    const val BOARD_NAMES = "board_names"
    const val AUTO_SYNC = "auto_sync"

    private fun sp(ctx: Context) =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun get(ctx: Context, key: String, def: Boolean): Boolean =
        sp(ctx).getBoolean(key, def)

    fun set(ctx: Context, key: String, value: Boolean) {
        sp(ctx).edit().putBoolean(key, value).apply()
    }

    fun autoFloat(ctx: Context) = get(ctx, AUTO_FLOAT, false)
    fun monet(ctx: Context) = get(ctx, MONET, true)
    fun boardNames(ctx: Context) = get(ctx, BOARD_NAMES, false)
    fun autoSync(ctx: Context) = get(ctx, AUTO_SYNC, true)
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AccentGold,
        modifier = Modifier.padding(top = 22.dp, bottom = 4.dp)
    )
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
            Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingAction(
    title: String, desc: String, action: String, enabled: Boolean = true, onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
            Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        TextButton(onClick = onClick, enabled = enabled) { Text(action) }
    }
}

@Composable
private fun AboutLink(icon: ImageVector, label: String, note: String?, url: String) {
    val ctx = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clickable {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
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
    monet: Boolean,
    onMonetChange: (Boolean) -> Unit,
    syncing: Boolean,
    onSyncNow: () -> Unit,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    var autoFloat by remember { mutableStateOf(Prefs.autoFloat(ctx)) }
    var boardNames by remember { mutableStateOf(Prefs.boardNames(ctx)) }
    var autoSync by remember { mutableStateOf(Prefs.autoSync(ctx)) }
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

        SectionLabel("Floating panel")
        SettingAction(
            "Panel sizes",
            "List and guide panel sizes you set with the resize grip",
            "Reset"
        ) {
            ctx.getSharedPreferences("overlay", Context.MODE_PRIVATE).edit().clear().apply()
            Toast.makeText(ctx, "Panel sizes reset to default", Toast.LENGTH_SHORT).show()
        }
        SettingToggle(
            "Auto-start floating",
            "Show the floating tab automatically when the app opens",
            autoFloat
        ) {
            autoFloat = it
            Prefs.set(ctx, Prefs.AUTO_FLOAT, it)
        }

        SectionLabel("Appearance")
        SettingToggle(
            "Wallpaper colors",
            "Tint the app with your wallpaper's colors (Monet). Off uses the fixed dark theme",
            monet
        ) { onMonetChange(it) }
        SettingToggle(
            "Board names by default",
            "Show champion names on the positioning board without flipping the switch each time",
            boardNames
        ) {
            boardNames = it
            Prefs.set(ctx, Prefs.BOARD_NAMES, it)
        }

        SectionLabel("Comp data")
        SettingToggle(
            "Auto-sync on launch",
            "Check for updated comp data every time the app opens",
            autoSync
        ) {
            autoSync = it
            Prefs.set(ctx, Prefs.AUTO_SYNC, it)
        }
        SettingAction(
            "Sync now",
            "Set 19 · Patch ${data.patch} · ${data.guides.size} guides · " +
                "${data.tiers.sumOf { t -> t.second.size }} comps in the list",
            if (syncing) "Syncing…" else "Sync",
            enabled = !syncing
        ) { onSyncNow() }

        SectionLabel("Troubleshooting")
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

        // ----- About: app-info page style (name + version header,
        // official-links card, comp-data card) -----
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
                .background(MaterialTheme.colorScheme.surfaceContainer)
        ) {
            AboutLink(
                AppIcons.Code, "GitHub", null,
                "https://github.com/Hyakei/tft-comps-apk"
            )
            HorizontalDivider(
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            )
            AboutLink(
                AppIcons.Globe, "TFT Academy", "comp data",
                "https://tftacademy.com"
            )
            HorizontalDivider(
                Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            )
            AboutLink(
                AppIcons.Globe, "Mobalytics", "unlock data",
                "https://mobalytics.gg/tft"
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(top = 16.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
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
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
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
