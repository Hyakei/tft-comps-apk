# TFT Comps — Android App

Unofficial companion app built from the TFT Academy tier list:
https://tftacademy.com/tierlist/comps

**Content (Set 19, Patch 18.7)**
- Tier list: S / A / B / C comps, searchable
- Full in-app guides for the two S-tier comps: Foxtrot Ahri and Goth Baddie
- Every other comp links out to its full guide on TFT Academy
- Works offline (data is bundled in `app/src/main/assets/index.html`)

## Get the APK via GitHub Actions

1. Create a new empty GitHub repo (no README).
2. Push this folder to it:

```bash
cd tft-comps-apk
git init
git add .
git commit -m "TFT Comps app"
git branch -M main
git remote add origin https://github.com/<username>/<repo>.git
git push -u origin main
```

3. In the repo: **Actions** tab > **Build APK** runs automatically.
4. When it finishes green, open the run > **Artifacts** > download `tft-comps-debug-apk`.
5. Inside is `app-debug.apk` — install it on Android (debug build, allow install from your browser/files app if asked).

To rebuild manually: Actions > Build APK > Run workflow.

## Tech

- Native Android, single WebView activity, no third-party dependencies
- Package: `com.tftcomps.app` — Min SDK 24, Target/Compile SDK 34, Java 17, AGP 8.5.2
- UI/data live in `app/src/main/assets/index.html` — edit that file to update comps for a new patch, then push again for a fresh APK.
