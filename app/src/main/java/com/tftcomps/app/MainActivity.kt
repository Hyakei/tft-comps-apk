package com.tftcomps.app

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        setContent {
            TftTheme {
                var data by remember { mutableStateOf<CompData?>(null) }
                var query by remember { mutableStateOf("") }
                var selected by remember { mutableStateOf<Triple<String, String, String>?>(null) }

                LaunchedEffect(Unit) {
                    val bundled = withContext(Dispatchers.IO) {
                        DataRepo.loadBundled(this@MainActivity)
                    }
                    if (data == null) data = bundled
                    val remote = withContext(Dispatchers.IO) { DataRepo.fetchRemote() }
                    if (remote != null) data = remote
                }

                val d = data
                val sel = selected
                when {
                    d == null -> Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    )
                    sel != null -> {
                        BackHandler { selected = null }
                        GuideScreen(
                            d, sel.first, sel.second, sel.third,
                            onOpenComp = { n, t, s -> selected = Triple(n, t, s) },
                            onCopy = { copyCode(it) }
                        )
                    }
                    else -> CompList(
                        d, query, { query = it },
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
                                    Text("TFT Comps", fontSize = 19.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "Set 19 · Patch ${d.patch}",
                                        fontSize = 11.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box(
                                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .clickable { toggleOverlay() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.PictureInPictureAlt, "Floating mode",
                                        Modifier.size(19.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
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
