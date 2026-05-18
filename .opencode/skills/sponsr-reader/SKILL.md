---
name: sponsr-reader
description: |
  Use ONLY when working on the SponsrReader project (sponsr.ru offline Android reader).
  Covers: Python Playwright collector with Yandex SmartCaptcha handling, Android Jetpack
  Compose app with Room DB, Qwen3-Coder 480B code reviews via Ollama API, ADB deployment
  to Android 10+ devices, and the auth strategy (browser session persistence + WebView login).
---

# SponsrReader — Project Knowledge

## Project architecture

An offline-first Android reader for sponsr.ru subscriptions. Two subsystems:

1. **Python collector** (`python/collect_sponsr_samples.py`) — Playwright browser automation
   that captures authenticated page HTML + screenshots + metadata for parser/app development.
2. **Android app** (`android/`) — Kotlin + Jetpack Compose + Room DB + WorkManager sync.

## Yandex SmartCaptcha — auth strategy

Sponsr.ru uses **Yandex SmartCaptcha** (invisible/behavioral) at `/auth/signin/`.
Headless automation always fails. The approved strategy (reviewed by Qwen3-Coder 480B):

### Strategy A — Browser session persistence (Python collector, DEFAULT)
- `--reuse-session` is DEFAULT. Use `--no-reuse-session` to force re-login.
- Session validation: load `storage_state.json`, navigate to homepage, check for login button.
- Cookie expiry warning: parse `expires` field, warn if <3 days.
- Session shared at `sessions/latest/storage_state.json`.
- `--push-device [DEVICE_ID]` pushes samples via ADB.

### Strategy B — Android WebView login (for the app)
- User logs in manually via in-app WebView (captcha works naturally).
- Cookies persisted via `CookieManager` + `EncryptedSharedPreferences`.
- **NEVER** share sessions between Python and Android (different fingerprints).
- **NEVER** auto-fill credentials (triggers captcha).
- **NEVER** store passwords — only session cookies.

### Strategy C — undetected-chromedriver (FALLBACK)
- Only if Playwright session approach proves unreliable.

## Running the collector

```powershell
# First run (manual login in visible browser):
$env:SPONSR_LOGIN = "email"
$env:SPONSR_PASSWORD = "password"
.venv\Scripts\activate
python python/collect_sponsr_samples.py --since 2026-05-01

# Subsequent runs (reuses session automatically):
python python/collect_sponsr_samples.py --since 2026-05-01

# Force re-login:
python python/collect_sponsr_samples.py --no-reuse-session

# Push samples to Android device:
python python/collect_sponsr_samples.py --push-device
```

## Android app build & deploy

```powershell
# Build:
$env:JAVA_HOME = "c:\Program Files\Java\jdk-22"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd android
& "c:\Program Files\Java\jdk-22\bin\java.exe" -classpath "gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain assembleDebug

# Deploy (push to /data/local/tmp/ then pm install):
adb push android/app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/SponsrReader.apk
adb shell pm install -r /data/local/tmp/SponsrReader.apk
adb shell am start -n com.sponsr.reader/.MainActivity

# If INSTALL_FAILED_USER_RESTRICTED: enable "Install via USB" in Developer Options
```

## Qwen3-Coder 480B code reviews

The model runs on 8x A100 80GB GPUs at `http://10.10.20.219:11434`.

### Submitting reviews via Python script

```python
# python/qwen_review.py reads prompt from stdin, saves result to reviews/{label}.txt
.venv\Scripts\activate
Get-Content "path/to/prompt.txt" | python python/qwen_review.py "Label_Name"
```

### Review patterns used in this project
1. **Python collector** — security (credential handling, session storage), reliability (retry, error handling), heuristics quality
2. **Android data layer** — Room schema, DAO correctness, repository pattern, migration strategy, concurrency
3. **MainActivity** — ViewModel usage, LaunchedEffect patterns, navigation, lifecycle awareness
4. **UI screens** — accessibility, Compose best practices, pagination, long-press UX, empty states
5. **Reader/Settings/Worker** — tap zones, credential security, WorkManager best practices, file I/O
6. **Auth strategy plan** — reviewed and iterated (v2 passed clean)

### Review workflow
1. Write plan/analysis to `python/*.txt`
2. Submit to Qwen via the python script
3. Check for HIGH/CRITICAL issues using regex scanning
4. Update plan, re-submit until clean
5. Implement based on reviewed plan

## Project structure key files

```
sponsr-reader/
├── python/
│   ├── collect_sponsr_samples.py   # Collector (session-persistent, --push-device, --since)
│   └── qwen_review.py              # Ollama API review helper
├── android/app/src/main/
│   ├── java/com/sponsr/reader/
│   │   ├── MainActivity.kt         # NavHost + ViewModel wiring
│   │   ├── data/                   # Room: Author, Article, Bookmark, ReadingProgress + DAOs
│   │   ├── ui/
│   │   │   ├── home/HomeScreen.kt  # Dashboard with bottom nav
│   │   │   ├── articles/           # Article list with long-tap remove
│   │   │   ├── bookmarks/          # Bookmark list with type filter
│   │   │   ├── reader/ReaderScreen.kt  # WebView-rendered article + tap zones
│   │   │   ├── login/LoginScreen.kt    # WebView for manual login
│   │   │   └── settings/           # Login button + sync-since + cleanup
│   │   ├── viewmodel/SponsrViewModel.kt  # StateFlow-based data provider
│   │   └── worker/SponsrSyncWorker.kt    # Loads samples into Room
│   ├── res/                        # Strings (RU/EN), themes, network config
│   └── build.gradle.kts            # Dependencies: Compose, Room, WorkManager, JSoup
├── samples/                        # Captured sample HTML (gitignored)
├── sessions/                       # Saved browser sessions (gitignored)
└── reviews/                        # Qwen review outputs (gitignored)

## Key Android patterns

- **Navigation**: Single activity, Navigation Compose, 5 routes: home, articles, bookmarks, settings, login, reader/{articleId}
- **Data access**: SponsrViewModel (AndroidViewModel) with StateFlow. Home/Articles/Bookmarks read from vm.* StateFlows collected at NavHost level.
- **Reader**: WebView via AndroidView renders article.contentHtml. Three tap zones overlaid: top 28% (prev), middle 42% (next), bottom 86dp (menu). Purple/green tint feedback.
- **Settings**: Login button opens WebView login screen. Sync-since date filter. Date-based destructive cleanup with confirmation dialog.
- **Sync**: WorkManager CoroutineWorker reads sample files from external storage, parses HTML with JSoup, inserts into Room with optional date filter.

## Current bugs (device test, 2026-05-18)

| # | Screen | Bug | Severity |
|---|--------|-----|----------|
| B1 | Home | "Authorized" chip does not reflect actual auth state | HIGH |
| B2 | Settings → Login | WebView does not auto-close after login (Captcha not always triggered) | MEDIUM |
| B3 | Settings → Sync | Sync does nothing — no samples pushed to device | HIGH |
| B4 | Settings | "Automatic downloads" switch not wired to storage | LOW |
| B5 | Settings | "Page navigation hints" switch not wired to storage | LOW |

## Next-session priority

1. Fix Sync (B3) — push samples via ADB or add file picker
2. Fix Login auto-close (B2) — manual "done" button or better dashboard detection
3. Fix "Authorized" chip (B1) — wire to vm.isLoggedIn
4. Wire preference toggles (B4, B5) — DataStore/SharedPreferences
5. Phase 2 — Selector audit on 28 captured samples
6. Phase 3 — Parser pipeline

## Known issues (from Qwen review, May 2026)

- No ViewModel refactor for Reader screen (still uses LaunchedEffect + direct DAO)
- Destructive Room migration (`fallbackToDestructiveMigration()`) — acceptable for dev
- Article pagination buttons in ArticlesScreen are cosmetic (not wired)
- Snackbar undo for long-tap remove not implemented
- Bookmark filter chips don't actually filter by type
- Reader's `onPrevPage`/`onNextPage` callbacks are empty stubs
- No retry/backoff in collector for network failures
