# TFT Comps — Changelog

## v2.3.1 (2026-12-13)

### Install note
- Same signing key as v2.1.3 and later, so updating in place works — **if you're coming from a build older than TFT_TESTING_46 / v2.1.3, uninstall the old app first** (the signing key changed, and Android cannot overwrite an app signed with a different key)

### Floating overlay — MiniBar guide panel
- The MiniBar now expands (chevron button, or tap the comp name) into the full guide inside the same window — Team Code, Required Augment, Needs unlock, Sub Comps, Final Board, Augments, Traits, Early Units, Item Priority, Positioning, Flex/Alt Builds and Tips
- Unit, item and augment tiles open their stats sheets, just like in the app; the expand state is remembered

### Data
- **Unlock conditions now come from Little Buddy Bot**, refreshed on every data sync (previously a stale snapshot) — Yasuo now correctly shows 6 unique star levels, and True Damage Akali shows her own condition instead of K/DA Akali's
- Fixed Shyvana (and Locke, Sona, Tibbers) tiles not opening their stats; their Health now shows the correct 1000
- Comp data updated to patch 19.1c

## v2.3 (2026-12-08)

### Navigation — bottom bar
- New bottom navigation bar: **Comps · Stats · Info** — thumb-reachable destinations with the active one highlighted

### Info — reference tables (Little Buddy Bot)
- **Odds** tab: shop odds by level with bag sizes, augment tier odds by combination, player damage by stage, and opening encounter odds (searchable)
- **Trait Tables** tab: Prismatic Tour trait quests/effects, Collab orb odds by stage, 8-Bit high-score rewards, True Damage loot for all 12 Bling thresholds, Hyperpop hype milestones and reward pools, and Twisted Fate normal + special hands

### Augments
- New **Augments** tab in Stats: tier lists by rarity × stage with search and a detail sheet (stage chip + description), over 300 augments
- Guides gained a **recommended augments** card per comp: a simple row of augment icons with type pills (Econ / Items / Combat / Hero / Emblem) underneath — tap any icon for its detail sheet

### Guides & board
- Stage tips are now a **Game Plan** carousel: one full-width swipeable card per stage (Stage 2 / 3 / 4 / Level 9 cap; the last pill reads “Lv9 cap” to match the others), title anchor fixed while flipping stages
- Positioning board items are now **round icons along the bottom perimeter** of each hex (1 centered, 2 touching, 3 spread), ringed in the unit's cost color — the same style on guide tiles and list board rows
- Unlock padlock badges on the positioning board are drawn on top of neighboring hexes, so they are never covered
- Augments card background now matches the other guide cards

### Lists, favorites & themes
- **Favorites and Recents** pinned sections in the main list and the floating panel, with compact rows, a tier badge, and the tier sections always kept complete underneath
- Star toggle everywhere — list rows, guide title, MiniBar — and Settings toggles for showing/hiding each pinned section
- **Dark / Light / System** theme modes in Settings (Dark default, System follows the OS), with the gold accent and trait glyphs adapted for light mode
- Clear-search button in the header search field

### Data & maintenance
- First-launch loading is now cache → bundled → refresh, with a retry state if nothing loads
- Data validator extended with floors for augments and the Little Buddy Bot tables; CI bumps to current action versions

## v2.2 — TFT_TESTING_69 (2026-12-07)

### Install note
- Same signing key as v2.1.3 / v2.1.4, so updating in place works — **if you're coming from v2.1.2 or older, uninstall the old app first** (the signing key changed in v2.1.3, and Android cannot overwrite an app signed with a different key)

### Floating overlay — MiniBar is now its own window
- The MiniBar moved into a separate window from the panel: switching is instant hide-one/show-other, with no resize ghosting and no stale-surface flash
- Each window keeps its own position — the MiniBar drags anywhere on screen and remembers its spot; the panel drags separately and now stays clamped inside the screen
- Both windows build a fresh view every time they open, fixing the frozen panel after docking and reopening
- Tap a comp → MiniBar; ☰ → list; ‹ → back to MiniBar; — docks; the edge tab reopens whichever window was up
- A slow upward drag repositions the bar instead of docking it; a quick upward fling still docks
- MiniBar top row rebuilt: no style pill, the comp name gets the full remaining width, and all five buttons are fixed circles that can never clip or crush
- Panel opens near the top in landscape (in-game) and lower in portrait

### Overlay reliability
- Scroll position survives minimize/reopen and list ↔ guide switches (list position and guide scroll are both remembered)
- Reopening the panel no longer flashes "Loading comps…" — comp data and stats stay loaded while the overlay runs
- Float-button flow fixed: permission, panel-open, and overlay-off cases all behave
- The guide's ‹ — ✕ controls now sit in a fixed top bar above the scroll, so Team Code / Copy and section headers never slide underneath them

### Stats sheets
- Sheets opened from the overlay use nearly the full panel height (96%) with room above the resize grip
- Game counts are compact now (1.2M, 624.6K) so GAMES never wraps onto two lines; Mana shows as `0/30`
- Play rates are capped at 100% — some champions showed 124.3% before
- Item sheets show the recipe, the item description, and the top-12 best units for that item
- Champions tab tells same-name variants apart: Akali (K/DA) vs Akali (True Damage)
- "Needs unlock" rows in guides open the champion's stats when available

### Data & maintenance
- Stats regenerated (patch 19.1b): 91 champions, 144 items, 111 traits; the play-rate cap is now in the sync script itself
- `validate_data.py` now checks `stats.json` too (parses, bundled copy matches, icons exist)

## v2.1.4 — TFT_TESTING_55 (2026-12-05)

### Install note
- Same signing key as v2.1.3, so updating in place works — **if you're coming from v2.1.2 or older, uninstall the old app first** (the signing key changed in v2.1.3, and Android cannot overwrite an app signed with a different key)

### Stats sheets
- Unit and item sheets now follow your Wallpaper (Monet) colors instead of a fixed palette
- Swipe down anywhere on a sheet to dismiss it — not just the drag handle — with smooth snap-back; the inner list keeps scrolling normally
- Close (✕) button aligned flush with the sheet's right edge, and long champion names (e.g. Baron Nashor) no longer truncate early
- Trait chips wrap instead of clipping; sheet tables get a compact stacked layout on narrow screens

### Layout & responsiveness
- Final Board / Early / Flex tiles reflow to fewer columns when the floating panel is resized narrow
- Stats tables keep champion/item/trait names readable on narrow screens (the WIN RATE column hides below 340dp)
- Bigger tap targets across the floating UI and stats screens; guide Item Priority icons are now tappable and open the item's stats sheet
- Empty states: "No comps match" for empty searches, and a loading indicator while the floating panel loads data

### Settings — expanded & regrouped
- Sections grouped into themed cards: Floating panel, Appearance & Stats, Data & Updates, Troubleshooting
- New: overlay opacity slider (70–100%), hide the floating tab while the app is open, compact mode (tighter list/table spacing), separate resets for panel sizes and floating position
- Sync now refreshes comp data and stats and shows a summary; new Clear cache and Check for updates actions

## v2.1.3 — TFT_TESTING_49 (2026-12-05)

### Breaking / Install note
- New release signing key: the keystore moved out of the repo into GitHub Secrets and the app is now signed with a new key — **existing users must uninstall older builds before installing v2.1.3**, because Android and the in-app updater cannot overwrite an app signed with a different key. Once on v2.1.3, future updates install in place again

### Performance & Networking
- Live sync for `data.json` and `stats.json` now uses conditional ETag (`If-None-Match`) requests: unchanged data costs a tiny 304 response instead of a full download
- `IconCache` is now a bounded `LruCache` (4–16 MB, sized from device memory) instead of an unbounded map — lower RAM usage, especially while running as a floating overlay

### Codebase & Maintenance
- Kotlin sources reorganized into sub-packages: `data/`, `ui/`, `ui/guide/`, `ui/stats/`, `service/`, `util/`
- Large files split along their seams (stats tabs, guide sections, overlay UI) — no behavior changes
- `sync_stats.py` now takes its `patch` label from `data.json` so the two data files can't drift
- Removed the unused duplicate `DA_19_Ahri.webp` asset
- The 6-hour data auto-sync moved to a GitHub Actions workflow (`.github/workflows/sync-data.yml`)
- `README.md` rewritten: download & install, features, data sync, signing-key upgrade note, project layout

## v2.1.2 (2026-12-04)

### What's new
- **X Tier sub-ratings** — situational comps now show their A / B / C badge from TFT Academy on the comp card (Lifeguard Renekton A, Gu Feng B, He's Electric Kennen C, and the rest)
- **Floating overlay scroll fix** — returning from the mini bar to the full tier list now restores your scroll position instead of jumping to the top

### Data
- Patch 19.1b: Heartsteel and Sad Sax drop to C Tier; Samira Qiyana guide updated
- MetaTFT stats refreshed — 4 new items (Frying Pan, Radiant Bloodthirster, Radiant Titan's Resolve, Radiant Bramble Vest), Vladimir up to A

## v2.1.1 (2026-12-04)

### Fixed
- **Scroll position** — the tier list now remembers where you were. Open a comp from B Tier, press Back, and you land back at B Tier instead of jumping to the top. Typing in search still restarts the list at the top.

### Data
- Set 19 · Patch 19.1b — comp data and MetaTFT stats keep auto-syncing every 6 hours

## v2.1 (2026-12-04)

### What's new
- **In-app updates** — the app now checks GitHub Releases on startup and offers "Update Sekarang" with an in-app install when a newer version is out
- **Minimalist main list** — flat comp rows with hairline dividers and flat header buttons (trait chips kept)
- **Stats drawer** now opens when tapping units in Flex Units and Early Units too, not just the Final Board
- **Unlock counts fixed** — required unlocks are now counted from the Final Board only (e.g. Ionic Spazz correctly shows 2)

### Data
- Set 19 · Patch 19.1b — comp data and MetaTFT stats keep auto-syncing every 6 hours

## v2.0 — TFT_TESTING_9 (2026-12-03)

### Comp list — redesigned
- Compact slim header: plain "TFT Comps" title, patch as small text, icon-only Float button, slim search bar with icon
- Cards with a tier-colored left edge, a big carry hexagon with cost ring, the comp's style line, and named trait chips for ALL active traits (count 2+)
- Hexagon team strip with cost rings (same style as the guide pages), tier headers show comp counts
- S tier is back: Ahri Alune promoted from Foxtrot Ahri's sub comps to the main list (rule: any S-tier sub comp becomes a main comp in every sync)

### Unlock system (data: Mobalytics)
- 42 of 46 guides flagged when they use an unlockable champion — gold padlock badge with count in the list, badges on positioning hexes
- Guide "Needs unlock" section lists each champion with its exact unlock condition and level, from mobalytics.gg/tft/unlocks
- (Earlier tip-text extraction was incomplete and has been replaced)

### Floating mode — reworked
- The bubble no longer overlaps the panel; it hides while the panel is open
- Mini mode shows ONLY the mini bar: no native header, no clipping, no item icons; drag by the grip; expand is a proper button next to team-code and close
- Tap the mini bar to expand the FULL guide (sub comps included), exactly like the main app; closing it returns to the mini bar
- Full panel header is now an ultra-minimal 26dp strip (grip + collapse + close); the page header is hidden in floating mode

### Data
- Synced to TFT Academy's current tier list: 37 list comps + 9 variants = 46 guides (S tier empty on the site's main list; non-public comps kept by choice)
- Team planner codes for all 46 guides

## v1.9 — TFT_TESTING_6 (2026-12-03)

### Positioning board — rebuilt to match TFT Academy
- Item icons on the positioning board as mini-hexagon fans at the bottom edge of each hex (side items raised, middle lower; 1- and 2-item fans sit level)
- Hex rings colored by champion cost using the site's exact color table; hexagon shape and portrait inset match the site
- Real gaps between hexes — rows no longer nest or overlap
- Coordinates (A1–D7) removed; empty hexes are faint dark shapes
- "Show names" toggle under the board — names sit on the hex, clear of the item fans
- Star data is stored per unit but badges are not shown (removed by choice)

### Guides
- **Item Priority** section for all 40 comps (the site's carousel order), shown as item icons with separators; the old text item-priority lines were removed
- Section order now matches the site: Final Board → Level-Up Units → Traits → Early Units → Item Priority → Positioning → Flex Units → Alt Builds
- **Level-Up Units**: the flexible Lv 8/9/10 additions shown in a "+" box under the Final Board, as hexagon tiles with a level pill (26 comps) — items included where the site gives them
- **Traits** section for all 40 comps: every trait the final board activates, computed from the site's champion trait data plus board emblems; chips show icon + count + name, bordered by the breakpoint tier reached (bronze / silver / gold / prismatic), inactive traits dimmed
- **Alt Builds** section for the 22 comps that have one (mostly artifact builds); 25 new artifact/radiant item icons bundled
- **Required Augment** for 9 comps (the 7 X-tier hero augments, Gu Feng — The Immortal Journey, Kaynarina — Early Learnings): icon on the list row and a labeled header in the guide; new `augments/` icon set (9 icons)
- All unit displays are now hexagon tiles with cost rings and on-hex names: Final Board, Early Units, Flex Units, Level-Up Units, Alt Builds

### Comp list
- The 3 key-item icons were removed from comp rows
- A row now shows only the trait **emblem** (6 comps whose final board uses one) and/or the **required augment** icon (9 comps)

### App fixes
- **Back gesture** now closes an open guide and returns to the list instead of closing the app (MainActivity asks the page first, then falls back to history/exit)
- **Launcher icon** is now a proper adaptive icon — the artwork fills the whole icon shape instead of sitting small on a white plate (full-bleed foregrounds in 5 densities + background color)
- **Floating bubble** is a circle showing exactly the launcher icon (same image, same center crop as the launcher's mask, 1.5× center zoom + circular clip)

### Data / assets
- `data.json` regenerated (88 KB): positioning cells carry cost + stars, guides carry `iprio`, `reqaug`, `lvlup`, `alt`, `traits`
- New icons: 7 item components, 25 artifact/radiant items, 9 augments, 42 traits (74 item icons total)

## v1.8 — TFT_TESTING_5 (2026-12-03)
- In-app guides for all 33 comps (previously only the two S comps); sub comps (7 variants) open in-app — 40 guides total
- Live data sync verified working (app fetches `data.json` from the repo, bundled copy as offline fallback)
- 98 unit icons + 42 item icons bundled

## v1.7 — TFT_TESTING_4 (2026-12-03)
- Live data sync introduced: comp data moved to `data.json` in the repo; patch updates no longer need an APK rebuild
- Main-list "Team Code — Foxtrot Ahri" card removed (team code remains in the guide and the overlay mini bar)
- Build workflow switched to manual trigger only

## v1.6 — TFT_TESTING_3 (2026-12-03)
- DAK.GG-style comp list rows; X Tier (Situational) added — 33 comps total
- Overlay mini mode (compact bar while a guide is open in the floating panel)
- Sub comps section in guides; team code shown icon-only

## v1.5 — TFT_TESTING_2 (2026-12-03)
- Floating overlay ("display over other apps"): draggable bubble → floating guide panel
- Foxtrot Ahri team code with copy button

## v1.4 — TFT_TESTING_1 (2026-12-03)
- Hex positioning board (original design with coordinates)

## v1.3 (2026-12-02)
- Positioning section added to guides with the site's exact placements

## v1.2 (2026-12-02)
- App icon (Golden Spatula artwork) in all densities

## v1.1 (2026-12-02)
- Fixed signing keystore — updates install in place from this build on
- Full final boards with item icons for the S-tier guides

## v1.0 (2026-12-02)
- First build: Set 19 / Patch 18.7 tier list (25 comps), in-app guides for Foxtrot Ahri and Goth Baddie
