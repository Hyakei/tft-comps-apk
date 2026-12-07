package com.tftcomps.app.ui.guide


import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------- Guide screen (main app + expanded overlay share this) ----------
private val TRAIT_LEVEL_COLORS = listOf(
    Color(0xFF2C3242), Color(0xFFB0763A), Color(0xFF7D8AA0),
    Color(0xFFC9D4E0), Color(0xFFE5C15A), Color(0xFFEAB308)
)

@OptIn(ExperimentalLayoutApi::class)

@Composable
internal fun TraitChips(traits: List<TraitEntry>) {
    // FlowRow: chips keep their natural width and wrap as whole chips —
    // the old fixed 3-per-row chunking squeezed long names ("Bodyguard")
    // until the text itself wrapped inside the chip.
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        traits.forEach { t ->
            val border = TRAIT_LEVEL_COLORS.getOrElse(t.level) { TRAIT_LEVEL_COLORS[0] }
            Row(
                Modifier.clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, border, RoundedCornerShape(8.dp))
                    .padding(start = 4.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssetImage(
                    traitPath(t.api), Modifier.size(20.dp).clip(CircleShape),
                    tint = if (LocalIsDark.current) null else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(5.dp))
                Text(t.name, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                Spacer(Modifier.width(4.dp))
                Text(t.count.toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
    }
}
