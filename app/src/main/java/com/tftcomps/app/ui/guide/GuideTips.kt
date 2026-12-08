package com.tftcomps.app.ui.guide


import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ---------- Guide screen (main app + expanded overlay share this) ----------
/** Stage tips as a horizontally swipeable card carousel — one full-width
 *  card per stage (Stage 2 / 3 / 4 / Level 9 cap) with tappable stage
 *  pills under the row. Cards share the guide's surfaceVariant
 *  background so they match the other guide cards; content stays
 *  top-aligned (title anchor never moves between stages) and heights
 *  are measured per guide (tallest stage wins) so long tips never clip. */
@OptIn(ExperimentalFoundationApi::class)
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
    // No stage headings (free-form tips): keep the plain stacked list.
    if (parts.none { it.first }) {
        Column {
            parts.forEach { (_, text) ->
                Text(text, fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        return
    }
    // Group paragraphs under their heading into stages.
    val stages = remember(body) {
        val out = mutableListOf<Pair<String, List<String>>>()
        var title: String? = null
        var paras = mutableListOf<String>()
        fun flush() {
            if (paras.isNotEmpty()) out.add((title ?: "Guide") to paras.toList())
            paras = mutableListOf()
        }
        for ((isHead, text) in parts) {
            if (isHead) {
                flush()
                title = text
            } else {
                paras.add(text)
            }
        }
        flush()
        out
    }
    if (stages.isEmpty()) return
    SectionTitle("Game Plan")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val textMeasurer = rememberTextMeasurer()
        val textWidthDp = (maxWidth - 32.dp).coerceAtLeast(120.dp)
        val textWidthPx = with(density) { textWidthDp.roundToPx() }
        val bodyStyle = TextStyle(fontSize = 13.5.sp, lineHeight = 20.sp)
        val titleStyle = TextStyle(
            fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold
        )
        fun pxToDp(px: Int) = (px.toFloat() / density.density).roundToInt().dp
        // Uniform card height: tallest stage's measured content wins.
        // Remembered — measuring every paragraph on each recomposition
        // (scroll frames included) was wasted work.
        val cardHeight = remember(stages, textWidthPx) {
            stages.maxOf { (title, paras) ->
            val titleH = pxToDp(
                textMeasurer.measure(title, titleStyle, constraints = Constraints(maxWidth = textWidthPx)).size.height
            )
            var parasH = 0.dp
            paras.forEachIndexed { i, p ->
                if (i > 0) parasH = parasH + 6.dp
                parasH = parasH + pxToDp(
                    textMeasurer.measure(p, bodyStyle, constraints = Constraints(maxWidth = textWidthPx)).size.height
                )
            }
            24.dp + titleH + 8.dp + parasH + 4.dp
            }
        }.coerceAtLeast(132.dp)
        Column {
            // Reset the pager to Stage 2 when a different guide opens.
            key(body) {
                val pagerState = rememberPagerState(pageCount = { stages.size })
                val scope = rememberCoroutineScope()
                // One rounded window for the whole pager: pages are
                // transparent, so mid-swipe the two neighboring pages
                // merge into a single silhouette with no seam notch
                // where their individual corners would have met.
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth().height(cardHeight)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    beyondViewportPageCount = 1
                ) { page ->
                    val (title, paras) = stages[page]
                    Column(
                        Modifier.fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            title, style = titleStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        paras.forEachIndexed { i, p ->
                            if (i > 0) Spacer(Modifier.height(6.dp))
                            Text(
                                p, style = bodyStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                if (stages.size > 1) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        stages.forEachIndexed { i, (title, _) ->
                            if (i > 0) Spacer(Modifier.width(6.dp))
                            val selected = pagerState.currentPage == i
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(
                                        if (selected) LocalAccentGold.current
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    )
                                    .clickable {
                                        scope.launch { pagerState.animateScrollToPage(i) }
                                    }
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    // Shorten only the pill label so all four
                                    // pills stay a uniform width; the card
                                    // title keeps the full "Level 9 cap".
                                    when (title) {
                                        "Level 9 cap" -> "Lv9 cap"
                                        else -> title
                                    },
                                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                                    color = if (selected) Color(0xFF111111)
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Overlay mini bar ----------
