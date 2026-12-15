# TFT Comps — Android App

Unofficial companion app for Teamfight Tactics **Set 19** (the patch label is read automatically from TFT Academy on every data sync).  
Comp guides from [TFT Academy](https://tftacademy.com/tierlist/comps), stats from [MetaTFT](https://www.metatft.com), and unlock conditions from [Little Buddy Bot](https://www.littlebuddybot.com/en/set/).

<img src="docs/screenshot-tier-list.jpg" width="320" alt="TFT Comps — Set 19 tier list with comp cards">

## Download & Install

Download the APK from the **[Latest Release](https://github.com/Hyakei/tft-comps-apk/releases/latest)**.

- Requires **Android 7.0 (API 24)** or higher.
- If Play Protect warns about an unrecognized developer, tap **"Install anyway"** — the APK is self-signed.
- **Upgrading across the signing key migration:** If you installed an older build signed with the previous keystore, uninstall the old app first before installing newer releases. Once on the new key, future builds update in place.

## Features

- **Tier list** — All comps (S / A / B / C / X), searchable, with play-style chips (`Fast 8`, `1-Cost Reroll`, …), unlock badges, carry items shown directly on the hex, and pinned **Favorites / Recents** sections
- **Full in-app guides** — Team code copy, required augment, unlock list, sub-comps, level-up path, early / flex / alt units, item priority, and a positioning board with item fans and optional champion names
- **Floating overlay** — Edge tab that opens a resizable panel over the game with the comp list and full guide; the **MiniBar** floats in its own window and expands into the full guide in place (expand state remembered), each with back / dock / close controls
- **Unit stats drawer** — Tap any champion on the board for base stats per star level, performance, best builds, and best items (MetaTFT, Platinum+)
- **Stats menu** — Champions, Items, Traits, and Augments tables in a MetaTFT-style layout with cost/type filters, detail sheets, and search
- **Info tables** — Shop/augment odds, player damage, and trait reference tables (Little Buddy Bot)
- **In-app updater** — Checks GitHub Releases for newer versioned APKs and hands them straight to the Android installer
- **Material 3** — Dark / Light / System theme modes with dynamic wallpaper (Monet) colors

## Data & Live Sync

The app works offline using bundled assets and refreshes automatically when online:

- On launch, it checks for updated `data.json` (comps), `stats.json` (unit / item / trait stats), `augments.json`, and `lbb.json` (reference tables) from the repository root (`raw.githubusercontent.com`) and caches them on disk.
- Identical fallback copies live in `app/src/main/assets/` for first-launch and offline use.
- All files are **auto-synced every 6 hours** by GitHub Actions (`.github/workflows/sync-data.yml`): comps and augments from TFT Academy, stats from MetaTFT, unlock conditions and reference tables from Little Buddy Bot — so meta shifts and patch flips reach the app without needing a new APK. If Little Buddy Bot is unreachable the sync fails loudly instead of publishing stale unlock data.

### Sync Scripts

```bash
python3 scripts/sync_comps.py      # Sync data.json (root + assets)
python3 scripts/sync_stats.py      # Sync stats.json (root + assets)
python3 scripts/sync_augments.py   # Sync augments.json + icons (needs Pillow)
python3 scripts/sync_lbb.py        # Sync lbb.json reference tables (Little Buddy Bot)
python3 scripts/validate_data.py   # Validate generated data & icon references
```

## Build It Yourself

### GitHub Actions (Release APK)
Trigger the workflow manually: **Actions** → **Build APK** → **Run workflow**, then download the `tft-comps-release-apk` artifact.

Release signing uses GitHub Actions secrets (no keystore is committed to the repo):
- `KEYSTORE_BASE64` — Base64-encoded PKCS12 keystore
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

> **Keep an offline backup of the keystore behind `KEYSTORE_BASE64`.** GitHub
> Secrets are write-only — if the keystore is lost, the signing key changes and
> every existing install must uninstall/reinstall. Current release cert
> (v2.1.3 and later), SHA-256:
> `31:1D:42:FE:52:C3:92:EA:A8:0F:A3:E0:3D:E6:5F:AE:D3:C1:53:C8:62:F9:C5:CA:33:88:E3:6A:18:82:98:30`

### Local Build (Debug APK)
Debug builds work out of the box without any signing secrets.
Prerequisites: **JDK 17** and **Android SDK Platform 34** (`ANDROID_HOME` set,
or `sdk.dir` in `local.properties`). The Gradle wrapper is committed, so a
fresh clone builds directly (the first run downloads Gradle 8.7):

```bash
./gradlew assembleDebug
```

Pull requests and pushes to `main` are checked automatically
(`.github/workflows/pr-checks.yml`): data validation plus a debug build.

## Project Structure

```text
├── data.json / stats.json / augments.json / lbb.json  # Live-sync copies fetched by the app
├── scripts/                            # Data sync & validation scripts
└── app/src/main/
    ├── assets/                         # Offline fallback JSON + WebP icons
    └── java/com/tftcomps/app/
        ├── MainActivity.kt             # App entry point
        ├── data/                       # Data, StatsData, AugmentsData, LbbData, JsonRepo, RemoteCache, Prefs
        ├── ui/
        │   ├── Ui.kt, AppIcons.kt      # Shared Compose UI & icons
        │   ├── SettingsScreen.kt       # Settings UI
        │   ├── guide/                  # Comp guide screen, board, units, traits, tips
        │   └── stats/                  # Stats menu tabs & unit/item detail sheets
        ├── service/                    # Floating OverlayService, UI & lifecycle owners
        └── util/                       # GitHubUpdater, CrashLog
```

## Telegram Bot (GitHub Monitor)

Folder [`telegram-bot/`](telegram-bot/) berisi notifikasi Telegram berbasis GitHub Actions yang memantau repo ini (commit, release, PR, issue, dan workflow yang gagal) — jalan otomatis dari GitHub tanpa server (workflow: `.github/workflows/telegram-notify.yml`). Lihat panduan lengkapnya di [`telegram-bot/README.md`](telegram-bot/README.md).

## Tech Stack

- Native Android: **Kotlin + Jetpack Compose**, Material 3, no WebView
- Package: `com.tftcomps.app` — Min SDK 24, Target/Compile SDK 34, JDK 17, AGP 8.5.2, Gradle 8.7
- Release APKs are signed via CI secrets so updates install cleanly in place

## Disclaimer

Unofficial fan project. Not affiliated with Riot Games, TFT Academy, MetaTFT, or Little Buddy Bot. All game data and stats belong to their respective sources.
