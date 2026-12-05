package com.tftcomps.app.ui.guide


import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------- Guide screen (main app + expanded overlay share this) ----------
@Composable
internal fun BodySections(body: String) {
    if (body.isBlank()) return
    val parts = remember(body) {
        val out = mutableListOf<Pair<Boolean, String>>()
        val re = Regex("<(h4|p)>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL)
        for (m in re.findAll(body)) {
            val text = m.groupValues[2]
                .replace(Regex("<[^>]+>"), "")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
                .trim()
            if (text.isNotEmpty()) out.add((m.groupValues[1] == "h4") to text)
        }
        out
    }
    Column {
        parts.forEach { (isHead, text) ->
            if (isHead) {
                SectionTitle(text)
            } else {
                Text(text, fontSize = 14.sp, lineHeight = 21.sp, color = Color(0xFFDDE2EC), modifier = Modifier.padding(bottom = 6.dp))
            }
        }
    }
}

// ---------- Overlay mini bar ----------
