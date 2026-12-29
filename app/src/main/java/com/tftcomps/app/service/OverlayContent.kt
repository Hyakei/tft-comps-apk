package com.tftcomps.app.service

import com.tftcomps.app.data.*
import com.tftcomps.app.ui.*
import com.tftcomps.app.ui.guide.*

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// When the overlay last ran its load/refresh chain, process-wide:
// the service outlives individual panel compositions, so this is
// what tells a reopen whether the seeded payloads are fresh
// enough or due a background refresh.
private var lastOverlayLoadMs = 0L

@Composable
internal fun OverlayContent(
    context: android.content.Context,
    curMode: String,
    current: Triple<String, String, String>?,
    onCurrentChange: (Triple<String, String, String>) -> Unit,
    onSelectComp: (Triple<String, String, String>) -> Unit,
    onCloseGuide: () -> Unit,
    onCopy: (String) -> Unit,
    onDock: () -> Unit,
    onStop: () -> Unit,
    onOpenExternal: (String) -> Unit,
    // Scroll persistence owned by OverlayService (plain ints there):
    // the initial values seed the states if this composition is ever
    // recreated, and the callbacks keep the service's copy current.
    initialListIndex: Int = 0,
    initialListOffset: Int = 0,
    onListScrollChanged: (Int, Int) -> Unit = { _, _ -> },
    initialGuideScroll: Int = 0,
    initialGuideSlug: String? = null,
    onGuideScrollChanged: (String?, Int) -> Unit = { _, _ -> },
    // Data persistence owned by OverlayService: the payloads it
    // already loaded seed this composition (no "Loading comps…"
    // flash on reopen), and every load/refresh is reported back.
    initialData: CompData? = null,
    initialStats: StatsData? = null,
    initialAugments: AugmentTierData? = null,
    initialDoubleUp: DoubleUpData? = null,
    onDataLoaded: (CompData?, StatsData?, AugmentTierData?, DoubleUpData?) -> Unit =
        { _, _, _, _ -> },
    // Double Up panel state owned by OverlayService, same
    // pattern as the guide scroll: tab + open detail + list
    // scroll survive dock/reopen; selecting a Double Up comp
    // pins it to the MiniBar via onSelectDoubleUp.
    initialTab: String = "comps",
    onTabChanged: (String) -> Unit = {},
    initialDuDetailId: String? = null,
    onDuDetailChanged: (String?) -> Unit = {},
    onSelectDoubleUp: (DuComp) -> Unit = {},
    initialDuListIndex: Int = 0,
    initialDuListOffset: Int = 0,
    onDuListScrollChanged: (Int, Int) -> Unit = { _, _ -> },
    initialDuDetailScroll: Int = 0,
    onDuDetailScrollChanged: (String?, Int) -> Unit = { _, _ -> },
    // Search keyboard: the panel window is FLAG_NOT_FOCUSABLE so it
    // never steals focus from the game; the service drops that flag
    // only while the search field is focused, so the IME can show.
    onSearchFocusChange: (Boolean) -> Unit = {}
) {
    var data by remember { mutableStateOf(initialData) }
    var stats by remember { mutableStateOf(initialStats) }
    var augmentData by remember { mutableStateOf(initialAugments) }
    var doubleUp by remember { mutableStateOf(initialDoubleUp) }
    var tab by remember { mutableStateOf(initialTab) }
    // Panel-local: a fresh composition on reopen starts empty, so
    // the query resets whenever the panel closes/docks.
    var query by remember { mutableStateOf("") }
    var duDetailId by remember { mutableStateOf(initialDuDetailId) }
    var loadFailed by remember { mutableStateOf(false) }
    var favorites by remember { mutableStateOf(Prefs.favorites(context)) }
    var recents by remember { mutableStateOf(Prefs.recents(context)) }
    val scope = rememberCoroutineScope()
    // Cache-first loading, shared by the cold start and the error
    // screen's retry (mirrors MainActivity): disk cache first, bundled
    // asset immediately when there is no cache (no waiting out the
    // network timeouts on a first launch), then the refresh swaps in
    // only on a real payload change. loadFailed ends true only when
    // nothing could be loaded, so the UI offers a retry instead of
    // spinning forever.
    val reloadData: suspend () -> Unit = {
        loadFailed = false
        val autoSync = Prefs.autoSync(context)
        // Parallel: the three datasets are independent, so
        // their refresh timeouts overlap instead of stacking
        // (3 x 8s sequential worst case before).
        coroutineScope {
            listOf(
            async {
                loadChain(
                    current = { data }, setValue = { data = it },
                    loadCached = { DataRepo.loadCached(context) },
                    loadBundled = { DataRepo.loadBundled(context) },
                    refresh = { DataRepo.refresh(context) },
                    autoSync = autoSync
                )
            },
            async {
                loadChain(
                    current = { stats }, setValue = { stats = it },
                    loadCached = { StatsRepo.loadCached(context) },
                    loadBundled = { StatsRepo.loadBundled(context) },
                    refresh = { StatsRepo.refresh(context) },
                    autoSync = autoSync
                )
            },
            async {
                loadChain(
                    current = { augmentData }, setValue = { augmentData = it },
                    loadCached = { AugmentRepo.loadCached(context) },
                    loadBundled = { AugmentRepo.loadBundled(context) },
                    refresh = { AugmentRepo.refresh(context) },
                    autoSync = autoSync
                )
            },
            async {
                // Silent failure like stats: no Double Up data
                // only empties its tab, Comps is unaffected.
                loadChain(
                    current = { doubleUp }, setValue = { doubleUp = it },
                    loadCached = { DoubleUpRepo.loadCached(context) },
                    loadBundled = { DoubleUpRepo.loadBundled(context) },
                    refresh = { DoubleUpRepo.refresh(context) },
                    autoSync = autoSync
                )
            }
            ).awaitAll()
        }
        loadFailed = data == null
    }
    // Keep the service's copies current, so the next fresh
    // composition (the next reopen from the edge tab) starts with
    // this data already in hand and never flashes the loading state.
    LaunchedEffect(data, stats, augmentData, doubleUp) {
        onDataLoaded(data, stats, augmentData, doubleUp)
    }
    // Hoisted above the mode branches: selecting a comp unmounts the
    // list (mini bar / guide branch), which used to reset its scroll
    // to the top when coming back to the full tier list.
    // Sanitize the restored scroll position against the data the
    // list will first render. The item layout mirrors CompList:
    // pinned Favorites/Recent header+rows first (when shown), then
    // one header item per non-empty tier with its comp items, then a
    // trailing spacer item. Two failure modes otherwise: an index
    // past the end of a since-shrunk list, and — the visible one —
    // an offset saved against a tall comp card landing on a ~42dp
    // tier header after the data changed under the saved position:
    // LazyColumn then leaves a blank gap at the top of the list
    // (seen at the A→B boundary) until the next scroll re-anchors.
    val safeListIndex: Int
    val safeListOffset: Int
    val seedData = initialData
    if (seedData != null) {
        // Mirror CompList's pinned sections: favorites (when shown)
        // then recents (minus favorited slugs) occupy header+row items
        // before the tier sections, shifting every saved index.
        val favSlugs = Prefs.favorites(context)
        val pinnedFavSlugs = if (Prefs.showFavorites(context)) {
            seedData.tiers.flatMap { (_, comps) -> comps.map { it.second } }
                .filter { it in favSlugs }.toSet()
        } else emptySet()
        val tierSlugs = seedData.tiers.flatMap { (_, comps) -> comps.map { it.second } }.toSet()
        val pinnedRecentCount = if (Prefs.showRecents(context)) {
            Prefs.recents(context).count { it in tierSlugs && it !in pinnedFavSlugs }
        } else 0
        var idx = (if (pinnedFavSlugs.isNotEmpty()) 1 + pinnedFavSlugs.size else 0) +
            (if (pinnedRecentCount > 0) 1 + pinnedRecentCount else 0)
        var lastIndex = 0
        var indexIsHeader = pinnedFavSlugs.isNotEmpty() && initialListIndex == 0 ||
            pinnedRecentCount > 0 && initialListIndex == idx - pinnedRecentCount - 1
        for ((_, comps) in seedData.tiers) {
            if (comps.isEmpty()) continue
            if (initialListIndex == idx) indexIsHeader = true
            idx += 1 + comps.size
            lastIndex = idx // the trailing spacer item sits here
        }
        safeListIndex = initialListIndex.coerceIn(0, lastIndex)
        safeListOffset = if (indexIsHeader && safeListIndex == initialListIndex) {
            val headerPx = (42 * context.resources.displayMetrics.density).toInt()
            initialListOffset.coerceIn(0, headerPx)
        } else {
            initialListOffset
        }
    } else {
        safeListIndex = initialListIndex
        safeListOffset = initialListOffset
    }
    val overlayListState = rememberLazyListState(
        initialFirstVisibleItemIndex = safeListIndex,
        initialFirstVisibleItemScrollOffset = safeListOffset
    )
    LaunchedEffect(overlayListState) {
        snapshotFlow {
            overlayListState.firstVisibleItemIndex to
                overlayListState.firstVisibleItemScrollOffset
        }.collect { (i, o) -> onListScrollChanged(i, o) }
    }
    // Same hoisting for the guide's scroll: it survives the
    // guide <-> mini/list branch switches, and the service's saved
    // value/slug seed it when the panel's ComposeView is recreated
    // after a dock. It resets only when a different comp is
    // selected. Seeding guideScrollSlug with the saved slug matters:
    // without it, a composition recreated in guide mode would read
    // "slug changed" on its first frame and scroll the restored
    // guide back to 0.
    val guideScrollState = rememberScrollState(initial = initialGuideScroll)
    var guideScrollSlug by remember { mutableStateOf(initialGuideSlug) }
    LaunchedEffect(current?.third) {
        val slug = current?.third
        if (slug != null && slug != guideScrollSlug) {
            guideScrollState.scrollTo(0)
            guideScrollSlug = slug
        }
    }
    LaunchedEffect(guideScrollState, current?.third) {
        val slug = current?.third
        snapshotFlow { guideScrollState.value }
            .collect { v -> onGuideScrollChanged(slug, v) }
    }
    val duListState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialDuListIndex,
        initialFirstVisibleItemScrollOffset = initialDuListOffset
    )
    LaunchedEffect(duListState) {
        snapshotFlow {
            duListState.firstVisibleItemIndex to
                duListState.firstVisibleItemScrollOffset
        }.collect { (i, o) -> onDuListScrollChanged(i, o) }
    }
    val duDetailScrollState = rememberScrollState(initial = initialDuDetailScroll)
    var duDetailScrollId by remember { mutableStateOf(initialDuDetailId) }
    LaunchedEffect(duDetailId) {
        val id = duDetailId
        if (id != null && id != duDetailScrollId) {
            duDetailScrollState.scrollTo(0)
            duDetailScrollId = id
        }
    }
    LaunchedEffect(duDetailScrollState, duDetailId) {
        val id = duDetailId
        snapshotFlow { duDetailScrollState.value }
            .collect { v -> onDuDetailScrollChanged(id, v) }
    }
    LaunchedEffect(Unit) {
        // The service already holds this session's payloads (the
        // panel was reopened, or shown after the MiniBar window):
        // the states above were seeded from them, so it renders
        // instantly with no loading flash. But the service is
        // sticky and can live for days, so seeded data alone
        // froze the overlay at first-load payloads while the
        // 6-hourly sync moved on. Reopen therefore still runs
        // the chain in the background once the last load is over
        // an hour old: loadChain skips cache/bundled for slots
        // already filled and swaps in only a changed payload,
        // so nothing flashes. A missing payload (cold start, or
        // stats failed once) always reloads immediately.
        val seeded = initialData != null && initialStats != null && initialDoubleUp != null
        val due = System.currentTimeMillis() - lastOverlayLoadMs > 3_600_000L
        if (seeded && !due) return@LaunchedEffect
        lastOverlayLoadMs = System.currentTimeMillis()
        reloadData()
    }
    val d = data
    val cur = current
    when {
        d == null -> Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            if (loadFailed) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        "Couldn't load comp data", fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Check your connection, then try again.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { scope.launch { reloadData() } }) {
                        Text("Try again", fontSize = 12.sp)
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        Modifier.size(28.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Loading comps…", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        curMode == "guide" && cur != null -> GuideScreen(
            d, cur.first, cur.second, cur.third,
            favorite = cur.third in favorites,
            onToggleFavorite = {
                favorites = Prefs.toggleFavorite(context, cur.third)
            },
            onOpenComp = { n, t, s ->
                recents = Prefs.recordRecent(context, s)
                onCurrentChange(Triple(n, t, s))
            },
            onCopy = { onCopy(it) },
            stats = stats,
            augmentData = augmentData,
            onBack = { onCloseGuide() },
            onDock = { onDock() },
            onStop = { onStop() },
            scrollState = guideScrollState
        )
        tab == "doubleup" && duDetailId != null &&
            doubleUp?.comps?.any { it.id == duDetailId } == true -> {
            val comp = doubleUp!!.comps.first { it.id == duDetailId }
            Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(38.dp).clickable {
                            duDetailId = null
                            onDuDetailChanged(null)
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(AppIcons.Back, "Back to Double Up list", Modifier.size(20.dp))
                    }
                    Text(
                        comp.name, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    // Pin to MiniBar, mirroring how closing a
                    // guide lands on the MiniBar.
                    Box(
                        Modifier.height(38.dp).clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { onSelectDoubleUp(comp) }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            "MiniBar", fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier.size(38.dp).clickable { onDock() },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            Modifier.size(30.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(AppIcons.Minus, "Dock panel", Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        Modifier.size(38.dp).clickable { onStop() },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            Modifier.size(30.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Close, "Close panel", Modifier.size(16.dp))
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    DoubleUpDetail(comp, onCopy, stats = stats, overlay = true, scrollState = duDetailScrollState)
                }
            }
        }
        else -> Box(Modifier.fillMaxSize()) {
            // The list fills the whole panel and its LazyColumn
            // scrolls up BEHIND the overlaid tab/control bar (the
            // guide, by contrast, keeps its controls in a fixed top
            // bar above its scroll content). topContentPadding
            // keeps the first row clear of the bar at index 0 only.
            if (tab == "doubleup") {
                val du = doubleUp
                if (du == null) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Double Up data unavailable",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(horizontal = 10.dp),
                        state = duListState
                    ) {
                        item { Spacer(Modifier.height(52.dp)) }
                        doubleUpTierItems(du.comps, overlay = true) { comp ->
                            duDetailId = comp.id
                            onDuDetailChanged(comp.id)
                        }
                        item { Spacer(Modifier.height(12.dp)) }
                    }
                }
            } else {
                CompList(
                    d, query,
                    onQuery = { newQuery ->
                        if (newQuery != query) {
                            query = newQuery
                            // Filter change restarts at the top, same
                            // as the main app.
                            scope.launch { overlayListState.scrollToItem(0) }
                        }
                    },
                    onOpen = { n, t, s ->
                        recents = Prefs.recordRecent(context, s)
                        onSelectComp(Triple(n, t, s))
                    },
                    onOpenExternal = { slug -> onOpenExternal(slug) },
                    overlay = true,
                    topContentPadding = 56.dp,
                    listState = overlayListState,
                    compact = Prefs.compactMode(context),
                    favorites = favorites,
                    recents = recents,
                    onToggleFavorite = { slug ->
                        favorites = Prefs.toggleFavorite(context, slug)
                    },
                    showFavorites = Prefs.showFavorites(context),
                    showRecents = Prefs.showRecents(context),
                    onSearchFocusChange = onSearchFocusChange
                )
            }
            Row(
                Modifier.align(Alignment.TopStart)
                    .padding(start = 10.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("comps" to "Comps", "doubleup" to "Double Up")
                    .forEach { (id, label) ->
                        val active = tab == id
                        Box(
                            // Fixed height: with a large system font
                            // scale the tab text grew the bar past the
                            // search row's top padding and the pill
                            // overlapped the tabs (device screenshot).
                            Modifier.height(38.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable {
                                    tab = id
                                    onTabChanged(id)
                                }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label, fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active)
                                    MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
            }
            Row(Modifier.align(Alignment.TopEnd).padding(end = 10.dp, top = 8.dp)) {
                // 38dp hit areas, 30dp visual circles aligned to
                // the end edge so they sit flush, not inset.
                Box(
                    Modifier.size(38.dp)
                        .clickable { onDock() },
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(AppIcons.Minus, "Dock panel", Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier.size(38.dp)
                        .clickable { onStop() },
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Close, "Close panel", Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
