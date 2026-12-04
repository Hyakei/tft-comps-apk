# TFT Comps — Android App

Unofficial companion app for Teamfight Tactics **Set 19 (Patch 19.1b)**.
Comp guides from [TFT Academy](https://tftacademy.com/tierlist/comps), stats from [MetaTFT](https://www.metatft.com), unlock conditions from [Mobalytics](https://mobalytics.gg/tft/unlocks).

## Download

**[Download TFT_COMPS.APK](https://github.com/Hyakei/tft-comps-apk/releases/download/TFT_TESTING_37/TFT_COMPS.APK)** — from the [latest release](https://github.com/Hyakei/tft-comps-apk/releases/tag/TFT_TESTING_37).

Install it on Android (min Android 7.0). If Play Protect blocks the install, tap **"Install anyway"** — the app is self-signed, which is why Google doesn't recognise it.

## Screenshot

<img src="docs/screenshot-tier-list.jpg" width="320" alt="TFT Comps — Set 19 tier list with comp cards">

## Features

- **Tier list** — all comps (S / A / B / C / X), searchable, with play-style chips (Fast 8, 1-Cost Reroll, …), unlock badges, and each carry's items shown right on its hex
- **Full guides in-app** — team code copy, required augment, unlock list, sub comps, level-up path, early / flex / alt units, item priority, and a positioning board with item fans and optional champion names
- **Floating overlay** — an edge tab opens a resizable panel over the game: comp list, mini bar, and the full guide, each with its own back / dock / close buttons
- **Unit stats drawer** — tap any champion on the board: base stats per star level, performance, best builds and best items (MetaTFT, Platinum+)
- **Stats menu** — Champions, Items and Traits tables in MetaTFT layout, with cost / type filters, an item detail sheet, and search
- **Material 3** — dark theme with wallpaper (Monet) colors

## Data & updates

The app works offline with bundled data, and refreshes itself when online:

- On launch it fetches the newest `data.json` (comps) and `stats.json` (unit / item / trait stats) from this repo
- Both files are **auto-synced every 6 hours** — comps from TFT Academy, stats from MetaTFT — so tier changes and new stats reach the app without a new APK
- A new APK is only needed for app features, not for data

## Build it yourself

Builds are manual: **Actions** tab → **Build APK** → **Run workflow** → download the `tft-comps-release-apk` artifact when it finishes.

## Tech

- Native Android: **Kotlin + Jetpack Compose**, Material 3, no WebView
- Package: `com.tftcomps.app` — Min SDK 24, Target/Compile SDK 34, JDK 17, AGP 8.5.2, Gradle 8.7
- Release builds are signed with a fixed keystore, so every build updates in place

## Disclaimer

Unofficial fan project. Not affiliated with Riot Games, TFT Academy, MetaTFT, or Mobalytics. All game data and stats belong to their respective sources.
