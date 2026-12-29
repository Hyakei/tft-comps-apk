package com.tftcomps.app.ui

import com.tftcomps.app.data.*

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

// ---------- Theme: Material 3, Monet dynamic color on Android 12+ ----------

private val StaticDark = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    primaryContainer = Color(0xFF004A77),
    onPrimaryContainer = Color(0xFFC2E7FF),
    background = Color(0xFF111318),
    surface = Color(0xFF1D2026),
    surfaceVariant = Color(0xFF262B33),
    onBackground = Color(0xFFE3E5EA),
    onSurface = Color(0xFFE3E5EA),
    onSurfaceVariant = Color(0xFF9AA0A8),
    outline = Color(0xFF3A3F47)
)

private val StaticLight = lightColorScheme(
    primary = Color(0xFF8A6D1F),
    primaryContainer = Color(0xFFF3E5B8),
    onPrimaryContainer = Color(0xFF4A3900),
    background = Color(0xFFF7F5EF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEAE4D6),
    onBackground = Color(0xFF1C1A15),
    onSurface = Color(0xFF1C1A15),
    onSurfaceVariant = Color(0xFF6B6659),
    outline = Color(0xFFC9C2B2)
)

@Composable
fun TftTheme(dynamic: Boolean = true, dark: Boolean = true, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme = if (dynamic && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else if (dark) {
        StaticDark
    } else {
        StaticLight
    }
    // Gold accents readable on both schemes (the fixed #C8AA6E is too
    // pale on a light background, so light mode uses a darker gold).
    CompositionLocalProvider(
        LocalAccentGold provides (if (dark) AccentGold else Color(0xFF8A6D1F)),
        LocalIsDark provides dark
    ) {
        MaterialTheme(colorScheme = scheme) {
            // A root Surface is what sets the content color (onBackground)
            // for everything inside; without it, plain Text falls back to
            // black, which made titles and comp names nearly invisible on
            // the dark Monet background.
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                content = content
            )
        }
    }
}

val Gold = Color(0xFFFFD76A)
val AccentGold = Color(0xFFC8AA6E)

/** Dark-mode gold accent, or a darker gold in light mode. */
val LocalAccentGold = staticCompositionLocalOf { AccentGold }

/** Whether the current theme is dark (for tinting white glyph icons). */
val LocalIsDark = staticCompositionLocalOf { true }

// ---------- Hexagon shape (pointy-top, REGULAR hexagon: 1 : 1.155) ----------
// Vertices reach the full 0% / 100% edges; callers must give the box a
// height of width * 1.155f so all six sides come out equal.

// createOutline runs every time the shape is drawn (background/border/
// clip), and a spec has to walk the list item by item, so the same six
// point Path used to be rebuilt for every visible hex on every frame.
// The sizes repeat (46dp thumb, 26dp board, 20dp pinned, 60dp tile…), so
// a tiny cache keyed by pixel size keeps the draw path allocation-free.
private val hexOutlineCache = HashMap<Long, Outline>(8)
private val roundedHexOutlineCache = HashMap<Long, Outline>(8)

private fun cacheOutline(
    cache: HashMap<Long, Outline>,
    key: Long,
    outline: Outline
): Outline {
    // A handful of sizes covers every hex on screen; if a caller ever
    // churns through more, dropping the cache is cheaper than growing.
    if (cache.size >= 8 && !cache.containsKey(key)) cache.clear()
    cache[key] = outline
    return outline
}

private fun sizeKey(size: Size): Long =
    (size.width.toRawBits().toLong() shl 32) or
        (size.height.toRawBits().toLong() and 0xffffffffL)

object HexShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val key = sizeKey(size)
        hexOutlineCache[key]?.let { return it }
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.50f, 0f)
            lineTo(w, h * 0.25f)
            lineTo(w, h * 0.75f)
            lineTo(w * 0.50f, h)
            lineTo(0f, h * 0.75f)
            lineTo(0f, h * 0.25f)
            close()
        }
        return cacheOutline(hexOutlineCache, key, Outline.Generic(p))
    }
}

/** Same hexagon with subtly rounded corners, like the site's SVG hexes. */
object RoundedHexShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val key = sizeKey(size)
        roundedHexOutlineCache[key]?.let { return it }
        val w = size.width
        val h = size.height
        val pts = listOf(
            Offset(w * 0.50f, 0f),
            Offset(w, h * 0.25f),
            Offset(w, h * 0.75f),
            Offset(w * 0.50f, h),
            Offset(0f, h * 0.75f),
            Offset(0f, h * 0.25f)
        )
        val r = minOf(w, h) * 0.09f
        fun cut(a: Offset, b: Offset, d: Float): Offset {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy)
            return Offset(a.x + dx / len * d, a.y + dy / len * d)
        }
        val p = Path()
        for (i in pts.indices) {
            val v = pts[i]
            val p1 = cut(v, pts[(i + pts.size - 1) % pts.size], r)
            val p2 = cut(v, pts[(i + 1) % pts.size], r)
            if (i == 0) p.moveTo(p1.x, p1.y) else p.lineTo(p1.x, p1.y)
            p.quadraticBezierTo(v.x, v.y, p2.x, p2.y)
        }
        p.close()
        return cacheOutline(roundedHexOutlineCache, key, Outline.Generic(p))
    }
}

// ---------- Asset images ----------

@Composable
fun AssetImage(path: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, tint: Color? = null) {
    val ctx = LocalContext.current
    var bmp by remember(path) { mutableStateOf<Bitmap?>(IconCache.peek(path)) }
    LaunchedEffect(path) {
        if (bmp == null) {
            bmp = withContext(Dispatchers.IO) { IconCache.load(ctx, path) }
        }
    }
    val b = bmp
    val imageBitmap = remember(b) { b?.asImageBitmap() }
    if (imageBitmap != null) {
        Image(
            imageBitmap, null, modifier, contentScale = contentScale,
            colorFilter = tint?.let { ColorFilter.tint(it) }
        )
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

fun unitPath(icon: String) = "units/$icon"
fun itemPath(api: String) = "items/$api.webp"
fun traitPath(api: String) = "traits/$api.webp"
fun augmentPath(api: String) = "augments/$api.webp"

// ---------- Hex unit ----------

/** A hexagon portrait with a cost-colored ring. */
@Composable
fun HexUnit(
    iconPath: String,
    cost: Int,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = HexShape,
    inner: Float = 0.86f
) {
    Box(
        modifier.size(size, size * 1.155f)
            // Shaped background, not clip+background: avoids an extra
            // offscreen graphics layer for every hex in the scrolling list.
            .background(ringColor(cost), shape),
        contentAlignment = Alignment.Center
    ) {
        AssetImage(iconPath, Modifier.fillMaxSize(inner).clip(shape))
    }
}

/** Hex + round items along its bottom edge + name, as used in board/early/flex lists. */
@Composable
fun UnitTile(e: UnitEntry, size: Dp = 60.dp, showName: Boolean = true) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(size + 6.dp)) {
        Box(Modifier.size(size, size * 1.155f)) {
            HexUnit(unitPath(e.icon), e.cost, size)
            if (e.items.isNotEmpty()) {
                // Round items on the bottom perimeter (same design as the
                // positioning board): 1 centered on the bottom vertex,
                // 2 touching side by side under it, 3 along both lower
                // edges. Border = unit cost color.
                val iw = size * 0.36f
                val sideY = iw * 0.5f - (size * 1.155f) * 0.12f
                val placed = remember(e, size) {
                    when (e.items.size) {
                        1 -> listOf(Triple(e.items[0], 0.dp, iw * 0.5f))
                        2 -> listOf(
                            Triple(e.items[0], -(size * 0.17f), iw * 0.5f),
                            Triple(e.items[1], size * 0.17f, iw * 0.5f)
                        )
                        else -> listOf(
                            Triple(e.items[0], -(size * 0.33f), sideY),
                            Triple(e.items[1], 0.dp, iw * 0.5f),
                            Triple(e.items[2], size * 0.33f, sideY)
                        )
                    }
                }
                placed.forEach { (api, xo, yo) ->
                    // Ring + portrait in one node: the cost-colored
                    // background shows through the 8% padding, so no
                    // wrapper Box is needed per item.
                    AssetImage(
                        itemPath(api),
                        Modifier.align(Alignment.BottomCenter)
                            .offset(x = xo, y = yo)
                            .size(iw)
                            .background(ringColor(e.cost), CircleShape)
                            .padding(iw * 0.08f)
                            .clip(CircleShape)
                    )
                }
            }
        }
        if (e.items.isNotEmpty()) {
            Spacer(Modifier.height(size * 0.20f))
        } else {
            Spacer(Modifier.height(13.dp))
        }
        if (showName) {
            Text(
                e.name, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, lineHeight = 12.sp, modifier = Modifier.padding(top = 1.dp)
            )
        }
    }
}

// ---------- Tier badge / chips ----------

@Composable
fun TierBadge(tier: String, size: Dp = 30.dp) {
    Box(
        Modifier.size(size)
            .background(TIER_COLORS[tier] ?: Color.Gray, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(tier, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Color(0xFF111111))
    }
}

@Composable
fun TraitChip(api: String, name: String, count: Int) {
    Row(
        Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            .padding(start = 3.dp, end = 7.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AssetImage(
            traitPath(api), Modifier.size(15.dp).clip(CircleShape),
            // Trait glyphs are white silhouettes (meant for dark chips);
            // tint them to the variant foreground in light mode.
            tint = if (LocalIsDark.current) null else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(4.dp))
        Text(name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(3.dp))
        Text(count.toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = LocalAccentGold.current)
    }
}

/** Small A/B/C sub-rating badge for X Tier (situational) comp cards. */
@Composable
fun XBadge(letter: String) {
    Box(
        Modifier.size(17.dp)
            .background(TIER_COLORS[letter] ?: Color.Gray, CircleShape)
            // Cutout ring in the theme background so the badge blends
            // with whatever surface/Monet color sits behind the hex.
            .border(1.5.dp, MaterialTheme.colorScheme.background, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            letter,
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color(0xFF14100C),
            textAlign = TextAlign.Center,
            style = LocalTextStyle.current.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeight = 11.sp
            )
        )
    }
}

@Composable
fun UnlockBadge(count: Int) {
    Row(
        Modifier.background(Color(0xFF3A2C14), CircleShape)
            .border(1.dp, Color(0xFF8A6D1F), CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Lock, null, Modifier.size(11.dp), tint = Gold)
        Spacer(Modifier.width(4.dp))
        Text(count.toString(), fontSize = 12.sp, color = Gold)
    }
}

@Composable
private fun PinnedHeader(title: String, count: Int, overlay: Boolean, favorite: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (overlay) 10.dp else 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (favorite) {
            Icon(
                Icons.Filled.Star, null,
                Modifier.size(if (overlay) 20.dp else 24.dp), tint = LocalAccentGold.current
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            title, fontSize = if (overlay) 13.sp else 16.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.weight(1f))
        Text(
            "$count comp${if (count == 1) "" else "s"}",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CompEntryRow(
    data: CompData,
    name: String,
    tier: String,
    slug: String,
    overlay: Boolean,
    compact: Boolean,
    favorite: Boolean,
    onToggleFavorite: (String) -> Unit,
    onOpen: (String, String, String) -> Unit,
    onOpenExternal: (String) -> Unit,
    showDivider: Boolean,
    pinned: Boolean = false
) {
    val guide = data.guides[slug]
    if (guide != null) {
        CompRow(
            data, name, tier, slug, guide, overlay, compact,
            favorite = favorite, onToggleFavorite = { onToggleFavorite(slug) },
            pinned = pinned
        ) { onOpen(name, tier, slug) }
    } else {
        PlainRow(
            name, tier, overlay, compact,
            favorite = favorite, onToggleFavorite = { onToggleFavorite(slug) }
        ) { onOpenExternal(slug) }
    }
    if (overlay) {
        Spacer(Modifier.height(8.dp))
    } else if (showDivider) {
        // Minimalist main list: flat rows split by a hairline.
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        )
    }
}


// ---------- Universal search ----------

// Punctuation-insensitive matching: "kaisa" finds Kai'Sa and
// "ksante" finds K'Sante, case never matters.
private fun normalizeSearch(text: String): String =
    text.lowercase().filter { it.isLetterOrDigit() }

/** One searchable comp: main tier rows plus public sub comps. */
private data class SearchEntry(
    val name: String,
    val tier: String,
    val slug: String,
    val nameNorm: String,
    val boardNorm: List<String>,
    val traitNorm: List<String>
)

private fun searchEntries(data: CompData): List<SearchEntry> {
    val seen = HashSet<String>()
    val out = mutableListOf<SearchEntry>()
    fun add(name: String, tier: String, slug: String) {
        if (!seen.add(slug)) return
        val guide = data.guides[slug]
        out.add(
            SearchEntry(
                name, tier, slug,
                normalizeSearch(name),
                // Final Board only: flex/alt/level-up/unlock/early
                // units are deliberately not searchable (user call).
                guide?.board?.map { normalizeSearch(it.name) } ?: emptyList(),
                // Active traits only (level > 0); a 1-count inactive
                // trait would match half the tier list.
                guide?.traits?.filter { it.level > 0 }
                    ?.map { normalizeSearch(it.name) } ?: emptyList()
            )
        )
    }
    for ((tier, comps) in data.tiers) for ((name, slug) in comps) add(name, tier, slug)
    // Public sub comps are searchable too. A family parent whose
    // slug is the subs key and which holds no main tier row is the
    // non-public/promoted-out variant (e.g. Foxtrot Ahri): it stays
    // hidden, exactly as in the tier list.
    for ((parent, variants) in data.subs) {
        for ((name, tier, slug) in variants) {
            if (slug == parent && slug !in seen) continue
            add(name, tier, slug)
        }
    }
    return out
}

/** Relevance rank for one token: name 0, board unit 1, trait 2. */
private fun tokenRank(entry: SearchEntry, token: String): Int? = when {
    entry.nameNorm.contains(token) -> 0
    entry.boardNorm.any { it.contains(token) } -> 1
    entry.traitNorm.any { it.contains(token) } -> 2
    else -> null
}

private val TIER_ORDER = mapOf("S" to 0, "A" to 1, "B" to 2, "C" to 3, "X" to 4)

// ---------- Comp list ----------

@Composable
fun CompList(
    data: CompData,
    query: String,
    onQuery: (String) -> Unit,
    onOpen: (String, String, String) -> Unit,
    onOpenExternal: (String) -> Unit,
    overlay: Boolean,
    header: (@Composable () -> Unit)? = null,
    topContentPadding: Dp = 0.dp,
    listState: LazyListState = rememberLazyListState(),
    compact: Boolean = false,
    favorites: Set<String> = emptySet(),
    recents: List<String> = emptyList(),
    onToggleFavorite: (String) -> Unit = {},
    showFavorites: Boolean = true,
    showRecents: Boolean = true,
    onSearchFocusChange: (Boolean) -> Unit = {}
) {
    val q = query.trim().lowercase()
    // Pinned sections (favorites, then recents) shown above the tier
    // sections when not searching. They are shortcuts only: the same
    // comps still appear in their tier sections below, so the tier
    // list itself always stays complete.
    // Remembered: these scans over every tier ran on each recomposition
    // (every keystroke/scroll frame) before.
    val bySlug = remember(data) {
        mutableMapOf<String, Pair<String, String>>().also { m ->
            for ((tier, comps) in data.tiers) for ((name, slug) in comps) {
                m[slug] = name to tier
            }
        }
    }
    val pinnedFavorites = remember(data, favorites, showFavorites, q) {
        if (q.isNotEmpty() || !showFavorites) emptyList()
        else data.tiers.flatMap { (tier, comps) ->
            comps.filter { it.second in favorites }.map { Triple(it.first, tier, it.second) }
        }
    }
    val pinnedRecents = remember(data, recents, pinnedFavorites, showRecents, q) {
        if (q.isNotEmpty() || !showRecents) emptyList()
        else recents.mapNotNull { slug ->
            // Skip slugs already pinned above; when the Favorites
            // section is hidden, favorites can still show under Recent.
            if (pinnedFavorites.any { it.third == slug }) null
            else bySlug[slug]?.let { Triple(it.first, it.second, slug) }
        }
    }
    // Universal search: every whitespace-separated token must match
    // the comp name, a Final Board unit, or an active trait (tokens
    // may match different fields, so "ahri yuumi" works). Results
    // are one flat list ranked by relevance, then tier.
    val searchTokens = remember(query) {
        query.split(Regex("\\s+")).map { normalizeSearch(it) }.filter { it.isNotEmpty() }
    }
    val entries = remember(data) { searchEntries(data) }
    val searchResults = remember(entries, searchTokens) {
        if (searchTokens.isEmpty()) emptyList()
        else entries.mapNotNull { entry ->
            val ranks = searchTokens.map { tokenRank(entry, it) }
            if (ranks.any { it == null }) null
            else entry to ranks.sumOf { it!! }
        }.sortedWith(
            compareBy<Pair<SearchEntry, Int>> { it.second }
                .thenBy { TIER_ORDER[it.first.tier] ?: 99 }
                .thenBy { it.first.name }
        ).map { it.first }
    }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            // Overlay window has a fixed height and ADJUST_RESIZE does
            // not shrink it above the IME (landscape keyboard covered
            // the results); pad the content by the IME inset instead.
            // Main app already resizes, so no padding there.
            .then(if (overlay) Modifier.imePadding() else Modifier)
    ) {
        if (header != null) header()
        run {
            Row(
                Modifier.fillMaxWidth()
                    .padding(
                        start = if (overlay) 10.dp else 14.dp,
                        end = if (overlay) 10.dp else 14.dp,
                        // Overlay: clear the overlaid tab/control bar.
                        top = if (overlay) topContentPadding else 2.dp,
                        bottom = 2.dp
                    )
                    .clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Search, null, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                // BasicTextField, not Material3 TextField: the latter
                // carries ~16dp of internal vertical padding, so any
                // height under ~56dp clips the text/placeholder to a
                // sliver (the 42dp polish build). Here the 48dp row
                // is all usable text height.
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f).height(48.dp)
                        .onFocusChanged { onSearchFocusChange(it.isFocused) },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    "Search comp, unit, trait…",
                                    fontSize = 14.sp, maxLines = 1,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            inner()
                        }
                    }
                )
                if (query.isNotEmpty()) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .clickable { onQuery("") },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Close, "Clear search",
                            Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        val anyShown = q.isEmpty() || searchResults.isNotEmpty()
        LazyColumn(
            state = listState,
            // weight, not fillMaxSize: inside this Column the list must
            // take the space left below the header/search, otherwise it
            // measures a full screen height and overflows the Column
            // (which threw the bottom navigation bar to the top).
            modifier = Modifier.weight(1f)
                .padding(horizontal = if (overlay) 10.dp else 14.dp),
            // Overlay search row already cleared the tab bar above.
            contentPadding = PaddingValues(top = if (overlay) 8.dp else topContentPadding)
        ) {
            if (!anyShown) {
                item(key = "empty", contentType = "empty") {
                    Box(
                        Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No comps match",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (pinnedFavorites.isNotEmpty()) {
                item(key = "h-favorites", contentType = "pinned-header") {
                    PinnedHeader("Favorites", pinnedFavorites.size, overlay, favorite = true)
                }
                itemsIndexed(
                    pinnedFavorites,
                    key = { _, it -> "f-${it.third}" },
                    contentType = { _, _ -> "pinned" }
                ) { index, (name, tier, slug) ->
                    CompEntryRow(
                        data, name, tier, slug, overlay, compact,
                        favorite = true, onToggleFavorite = onToggleFavorite,
                        onOpen = onOpen, onOpenExternal = onOpenExternal,
                        showDivider = index < pinnedFavorites.lastIndex,
                        pinned = true
                    )
                }
            }
            if (pinnedRecents.isNotEmpty()) {
                item(key = "h-recent", contentType = "pinned-header") {
                    PinnedHeader("Recent", pinnedRecents.size, overlay, favorite = false)
                }
                itemsIndexed(
                    pinnedRecents,
                    key = { _, it -> "r-${it.third}" },
                    contentType = { _, _ -> "pinned" }
                ) { index, (name, tier, slug) ->
                    CompEntryRow(
                        data, name, tier, slug, overlay, compact,
                        favorite = slug in favorites, onToggleFavorite = onToggleFavorite,
                        onOpen = onOpen, onOpenExternal = onOpenExternal,
                        showDivider = index < pinnedRecents.lastIndex,
                        pinned = true
                    )
                }
            }
            if (q.isNotEmpty()) {
                // Flat result list: tier badge + comp name only, no
                // group headers, hints, board strip, or labels.
                itemsIndexed(
                    searchResults,
                    key = { _, it -> "s-${it.slug}" },
                    contentType = { _, _ -> "search-result" }
                ) { index, entry ->
                    Row(
                        Modifier.fillMaxWidth()
                            .then(
                                if (overlay) {
                                    Modifier.clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .border(
                                            1.dp,
                                            (TIER_COLORS[entry.tier] ?: Color.Gray)
                                                .copy(alpha = 0.55f),
                                            RoundedCornerShape(16.dp)
                                        )
                                } else Modifier
                            )
                            .clickable { onOpen(entry.name, entry.tier, entry.slug) }
                            .padding(
                                horizontal = if (overlay) 12.dp else 2.dp,
                                vertical = if (overlay) 10.dp else 12.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TierBadge(entry.tier, if (overlay) 24.dp else 26.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            entry.name,
                            fontSize = if (overlay) 13.5.sp else 16.5.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (overlay) {
                        Spacer(Modifier.height(8.dp))
                    } else if (index < searchResults.lastIndex) {
                        Box(
                            Modifier.fillMaxWidth().height(1.dp)
                                .background(
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                )
                        )
                    }
                }
            }
            for ((tier, comps) in if (q.isEmpty()) data.tiers else emptyList()) {
                val shown = comps
                if (shown.isEmpty()) continue
                item(key = "h-$tier", contentType = "tier-header") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = if (overlay) 10.dp else 16.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TierBadge(tier, if (overlay) 24.dp else 30.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "$tier Tier", fontSize = if (overlay) 13.sp else 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${shown.size} comp${if (shown.size == 1) "" else "s"}",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                itemsIndexed(
                    shown,
                    key = { _, it -> "c-${it.second}" },
                    contentType = { _, _ -> "comp" }
                ) { index, (name, slug) ->
                    CompEntryRow(
                        data, name, tier, slug, overlay, compact,
                        favorite = slug in favorites, onToggleFavorite = onToggleFavorite,
                        onOpen = onOpen, onOpenExternal = onOpenExternal,
                        showDivider = index < shown.lastIndex
                    )
                }
            }
            item(key = "bottom", contentType = "spacer") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** Small pill showing the comp's play style (Fast 8, 1-Cost Reroll…). */
@Composable
fun PlayChip(play: String) {
    Box(
        Modifier.background(
            MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(50)
        )
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            play.uppercase(), fontSize = 9.5.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompRow(
    data: CompData,
    name: String,
    tier: String,
    slug: String,
    guide: Guide,
    overlay: Boolean,
    compact: Boolean = false,
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    pinned: Boolean = false,
    onClick: () -> Unit
) {
    val tierColor = TIER_COLORS[tier] ?: Color.Gray
    val carryCost = remember(guide) {
        val file = guide.thumb.removePrefix("units/")
        (guide.board + guide.pos.flatten()).firstOrNull { it?.icon == file }?.cost ?: 5
    }
    Column(
        Modifier.fillMaxWidth()
            .then(
                if (overlay) {
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, tierColor.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                } else {
                    // Minimalist main list: no card fill, no tier border.
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(
                horizontal = if (overlay) 12.dp else 2.dp,
                vertical = when {
                    pinned -> 8.dp
                    compact && overlay -> 7.dp
                    compact -> 8.dp
                    overlay -> 10.dp
                    else -> 12.dp
                }
            )
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (!overlay) {
                Box {
                    HexUnit(guide.thumb, carryCost, 46.dp)
                    if (guide.xbadge != null) {
                        // Badge centre sits on the midpoint of the hex's
                        // upper-left sloped edge: (25% of 46dp width,
                        // 12.5% of its 53.13dp height) = (11.5, 6.64)dp,
                        // minus half the 17dp badge.
                        Box(
                            Modifier.align(Alignment.TopStart)
                                .offset(x = 3.dp, y = (-1.86).dp)
                        ) {
                            XBadge(guide.xbadge)
                        }
                    }
                }
                Spacer(Modifier.width(11.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Pinned rows sit outside their tier sections, so each
                    // row carries its own tier badge (same colors as the
                    // tier headers below) — otherwise a favorite/recent
                    // comp shows no tier at all.
                    if (pinned) {
                        TierBadge(tier, if (overlay) 22.dp else 26.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        name, fontSize = if (overlay) 13.5.sp else 16.5.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurface,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                    )
                    if (guide.play != null) {
                        Spacer(Modifier.width(6.dp))
                        PlayChip(guide.play)
                    }
                    if (guide.unlock.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        UnlockBadge(guide.unlock.size)
                    }
                    if (overlay && guide.xbadge != null) {
                        Spacer(Modifier.width(6.dp))
                        XBadge(guide.xbadge)
                    }
                    Spacer(Modifier.width(2.dp))
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .clickable { onToggleFavorite() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = if (favorite) "Remove from favorites" else "Add to favorites",
                            tint = if (favorite) LocalAccentGold.current
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (!pinned && guide.style.isNotEmpty()) {
                    Text(
                        guide.style, fontSize = if (overlay) 11.sp else 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                if (!overlay && !pinned) {
                    // Remembered: filtering/sorting allocates on every
                    // recomposition otherwise (row reuse, theme changes…).
                    val chips = remember(guide.traits) {
                        guide.traits.filter { it.count >= 2 }.sortedByDescending { it.count }
                    }
                    if (chips.isNotEmpty()) {
                        FlowRow(
                            Modifier.padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            chips.forEach { c -> TraitChip(c.api, c.name, c.count) }
                        }
                    }
                }
            }
        }
        if (guide.board.isNotEmpty()) {
            if (pinned) {
                // Compact pinned rows: a neat fixed-size strip, left-aligned
                // under the title. The full rows' weight-spaced slots look
                // sparse at small sizes and their item fans render as
                // clutter on 20–22dp hexes, so both are dropped here.
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    guide.board.forEach { e ->
                        HexUnit(unitPath(e.icon), e.cost, 20.dp)
                    }
                }
            } else {
                CompBoardStrip(guide.board)
            }
        }
    }
}


/**
 * Final-board unit strip shared by Comps and Double Up rows:
 * weight-spaced 26dp hexes with item fans along the bottom edge, so
 * every unit fits the row width on both surfaces.
 */
@Composable
internal fun CompBoardStrip(board: List<UnitEntry>) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        board.forEach { e ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
                HexUnit(unitPath(e.icon), e.cost, 26.dp)
                if (e.items.isNotEmpty()) {
                    // Round items along the bottom perimeter of
                    // the hex (same design as the positioning
                    // board): 1 centered on the bottom vertex,
                    // 2 touching under it, 3 along both lower
                    // edges. Border = unit cost color.
                    val iw = 26.dp * 0.36f
                    val sideY = iw * 0.5f - (26.dp * 1.155f) * 0.12f
                    val placed = remember(e) {
                        when (e.items.size) {
                            1 -> listOf(Triple(e.items[0], 0.dp, iw * 0.5f))
                            2 -> listOf(
                                Triple(e.items[0], -(26.dp * 0.17f), iw * 0.5f),
                                Triple(e.items[1], 26.dp * 0.17f, iw * 0.5f)
                            )
                            else -> listOf(
                                Triple(e.items[0], -(26.dp * 0.33f), sideY),
                                Triple(e.items[1], 0.dp, iw * 0.5f),
                                Triple(e.items[2], 26.dp * 0.33f, sideY)
                            )
                        }
                    }
                    placed.forEach { (api, xo, yo) ->
                        // Ring + portrait in one node (see
                        // UnitTile): saves a Box per item in
                        // every row of the scrolling list.
                        AssetImage(
                            itemPath(api),
                            Modifier.align(Alignment.BottomCenter)
                                .offset(x = xo, y = yo)
                                .size(iw)
                                .background(ringColor(e.cost), CircleShape)
                                .padding(iw * 0.08f)
                                .clip(CircleShape)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlainRow(
    name: String, tier: String, overlay: Boolean,
    compact: Boolean = false,
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (overlay) {
                    Modifier.clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                } else {
                    Modifier
                }
            )
            .clickable { onClick() }
            .padding(
                horizontal = if (overlay) 12.dp else 2.dp,
                vertical = if (compact) 8.dp else 12.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .clickable { onToggleFavorite() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Star,
                contentDescription = if (favorite) "Remove from favorites" else "Add to favorites",
                tint = if (favorite) LocalAccentGold.current
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(18.dp)
            )
        }
        Text("›", fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
