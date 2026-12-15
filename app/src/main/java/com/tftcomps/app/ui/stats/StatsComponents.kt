package com.tftcomps.app.ui.stats


import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Stats browser: Champions / Items / Traits tabs over the same stats.json
 * that feeds the unit drawer. Opened from the Stats bottom-nav destination.
 */
internal fun traitTier(avg: Double): String = when {
    avg <= 4.25 -> "S"
    avg <= 4.50 -> "A"
    avg <= 4.75 -> "B"
    avg <= 5.00 -> "C"
    else -> "D"
}

@Composable
internal fun EmptyNote(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text, fontSize = 13.sp, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal data class TraitRow(
    val api: String, val label: String,
    val avg: Double, val win: Double, val pick: Double, val games: Int
)
