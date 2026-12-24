# Clean Minimal Launcher — Android (Capacitor)

Step 2 scaffold: turning Kyle's iOS-style Clean Minimal Launcher prototype
into a real, installable Android home app via a Capacitor wrapper.
App ID: `com.kyle.cleanminimallauncher`

## What's here

| Path | What |
|---|---|
| `package.json` | Capacitor 6 deps (`@capacitor/core`, `android`, `cli`) |
| `capacitor.config.json` | App ID/name, `webDir: www` |
| `www/index.html` | Standalone web shell: iOS status bar, frosted clock widget, squircle icon grid, Search pill, frosted dock, home indicator. Calls the native plugin when present, demo tiles otherwise. |
| `android/app/src/main/AndroidManifest.xml` | **Merge template** — HOME/DEFAULT/LAUNCHER intent filters (makes it selectable as default Home app), `<queries>` for launchable apps, launcher activity flags. See comments in file. |
| `android/.../LauncherAppsPlugin.java` | Native plugin stub: `listApps()` (label + package + activity, sorted) and `launchApp({packageName})`. |
| `android/.../MainActivity.java` | Stock Capacitor activity + plugin registration. |
| `.github/workflows/build-debug-apk.yml` | Cloud build: produces a debug APK artifact, no computer needed. |

Note: the full `android/` Gradle project is **generated** by
`npx cap add android` (the workflow does this and overlays our native
files). Only the hand-written overlay files live in this repo.

## Next steps (exact)

### Step 4a — Cloud build the debug APK (no computer)
1. Create a free GitHub account (Kyle's own — not done for him).
2. Create a new repo, upload/push this folder's contents.
3. Repo → **Actions** tab → **Build debug APK** → **Run workflow**.
4. When green, open the run → download artifact
   `clean-minimal-launcher-debug-apk` → unzip → `app-debug.apk`.
   (Free GitHub Actions minutes cover this easily for a public repo;
   private repos get a monthly free allowance too.)

Alternatives if GitHub is a no: Codemagic / Bitrise free tiers do the
same Capacitor→APK build; or any borrowed computer with Android Studio:
`npm install && npx cap add android && npx cap sync && cd android && ./gradlew assembleDebug`.

### Step 5 — Install on the Moto G
1. Copy `app-debug.apk` to the phone (download link, USB, or Drive).
2. Tap it → allow "install unknown apps" for the browser/Files app → Install.
3. Settings → Apps → Default apps → **Home app** → Clean Minimal Launcher.
4. Press Home. To switch back: same setting, pick the old launcher.
   (Keep the old launcher installed — never uninstall your fallback.)

### Step 3 — Wire real apps (code, before/after first install)
- **Real icons**: in `LauncherAppsPlugin.listApps()`, render
  `info.loadIcon(pm)` to a Bitmap → PNG → base64 data URL; cache on disk.
  Biggest remaining chunk; do it off the UI thread or first open will jank.
- **Port the prototype UI** into `www/` (folders, App Library, icon packs,
  customization) replacing the demo tiles; persist layout in localStorage.
- **Badges**: needs a `NotificationListenerService` + Kyle granting
  notification access in Settings. Separate, optional.
- **Widgets**: real Android AppWidgets can't live inside a WebView easily —
  the prototype's widgets stay web-drawn. This is the main Capacitor limit.
- **Gestures**: swipe-up drawer etc. are web touch handlers; system
  gestures (swipe up from bottom = Home) belong to Android, not us.

### Step 6 — Test on device
Speed on 4GB RAM is the open question: cold start, drawer scroll,
returning Home. If it lags, options are trimming blur/backdrop-filter
(expensive), then native Kotlin rebuild only if needed.

## Signing notes
- **Debug APK** (this workflow): auto-signed with a throwaway debug key.
  Installs fine on Kyle's phone. Cannot go to Google Play, and a later
  release-signed build won't upgrade over it (uninstall first).
- **Release signing** (Play / sharing): generate a keystore ONCE and guard
  it — losing it means never updating the app under the same identity.
  `keytool -genkeypair -v -keystore release.keystore -alias launcher -keyalg RSA -keysize 2048 -validity 10000`
  Store it + passwords in GitHub Actions secrets (base64), never in the repo
  (`.gitignore` already excludes `*.keystore`/`*.jks`).
- **Google Play** (optional Step 7): $25 developer account, ID verification,
  signed **AAB** (`./gradlew bundleRelease`), target API 36 for new apps,
  closed test 12 testers × 14 days for new personal accounts.
  `QUERY_ALL_PACKAGES` is Play-restricted; launchers are an allowed use
  case but expect a declaration. Prefer the `<queries>` approach here.

## Honest limits
- Nothing here has been compiled yet — first real test is the Actions run.
- WebView launcher = heavier than Nova/Niagara; blur is the main cost.
- No real AppWidgets, no notification badges yet, icons not extracted yet.
- Default-home prompt behavior varies by Android version; setting it
  manually in Settings (Step 5) always works.
