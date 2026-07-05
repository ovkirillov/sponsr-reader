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

## Parser rules (Phase 2 — selector audit, DONE 2026-07-03)

`python/parser_rules.json` — extraction rules audited over 26 captured article pages
(25 accessible; 1 paywalled without subscription, legitimately body-less).
Coverage on accessible articles: 100% for post_id, title, published_at, author, body, images.

Priority of sources (article pages are Next.js SSR):
1. **`__NEXT_DATA__` JSON** (`script#__NEXT_DATA__`) — `props.pageProps.post.{id,title,date,text}`,
   `formatedBreakPost` (rendered body HTML chunks), `project.{project_title,project_url}`,
   `available` (false = paywalled, no body). `post.text` is a JSON string `{post_id, text}`.
2. **og:/article: meta + JSON-LD BlogPosting** — title, published_time, og:image, author.
3. **DOM class prefixes** — CSS-module hashes change on redeploy, match `[class*="postFull_title"]`,
   `[class*="postFull_postText"]`, `[class*="PostSecondHeader_date"]`.

Re-run the audit after collecting new samples: `python python/audit_selectors.py --write-rules`.

Body extraction subtlety: `post.text` is `{post_id, text, titleSearch, textSearch, ts}` and
`text` holds the COMPLETE body (video posts keep their embed there); `formatedBreakPost`
drops video embeds — fallback only.

## Parser pipeline (Phase 3, DONE 2026-07-03)

`python/parse_articles.py` turns raw captures into normalized packages the app imports as-is:

```
samples/sponsr_*/parsed/
  index.json                 # summary list
  <post_id>/article.json     # snake_case metadata + plain_text
  <post_id>/content.html     # cleaned body only (no scripts/handlers/site chrome)
  <post_id>/assets/*.jpg     # downloaded images; <img src> rewritten to relative assets/
```

- Runs automatically at the end of collection (`--no-parse` to skip); standalone:
  `python python/parse_articles.py [--assets] [--force]`.
- Tests: `cd python && ../.venv/Scripts/python.exe -m pytest test_parse_articles.py`
  (13 tests over the 26-sample corpus: coverage, golden article 155138, sanitization, packages).
- Push prefers `parsed/` (~850KB) over raw pages (~70MB) when index.json exists.
- `SponsrSyncWorker` imports `parsed/` first (real published_at, ready plain_text,
  `Article.packageDir` for offline assets) and falls back to legacy raw `authors/` scan.
- Reader renders with `file://<packageDir>/` base + `allowFileAccess` so relative
  `assets/` images work offline. Room schema v2 (destructive migration wipes on update — dev-only).

## Running the collector

```powershell
# First run (manual login in visible browser; credentials are never asked or auto-filled):
.venv\Scripts\activate
python python/collect_sponsr_samples.py --since 2026-05-01

# Subsequent runs (reuses session automatically):
python python/collect_sponsr_samples.py --since 2026-05-01

# Force re-login:
python python/collect_sponsr_samples.py --no-reuse-session

# Collect and push to device in one go:
python python/collect_sponsr_samples.py --push-device

# Push already-collected samples without re-collecting (newest samples/sponsr_* by default):
python python/collect_sponsr_samples.py --push-only
python python/collect_sponsr_samples.py --push-only samples/sponsr_20260518_014255 --push-device c2e5953d0906
```

Push target is the app's external files dir:
`/sdcard/Android/data/com.sponsr.reader/files/samples/sponsr_*/`. The `session/`
subfolder (cookies) is never pushed. adb is located via PATH or
`%LOCALAPPDATA%\Android\Sdk\platform-tools\`.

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
- **Reader** (paginated, 2026-07-03): WebView renders cleaned package content as CSS
  multi-columns with stride = exactly 100vw (portrait 1 column, landscape 2 via media query),
  so page N starts at scrollLeft = N * innerWidth. Key gotchas: `overflow:hidden` must be on
  the `#content` element itself (makes scrollWidth include overflow columns and enables
  programmatic scrollLeft; window.scrollTo does NOT work with body overflow hidden);
  rotation needs re-align via addOnLayoutChangeListener (page count and stride change).
  Tap zones: top 28% prev, middle 42% next, bottom 86dp menu (TOC/Mark/Text/Refresh;
  Mark bookmarks the current page). Progress (page/total) upserted per turn, restored on
  open. Pages are 0-based internally, 1-based in all UI. Known limitation: kinescope video
  embeds show "Доступ запрещен" offline (referer check) — needs a placeholder link later.
- **Settings**: Login button opens WebView login screen. Sync-since date filter. Date-based destructive cleanup with confirmation dialog.
- **DB integrity** (2026-07-06): `SponsrDatabase.verifyIntegrity(context)` runs `PRAGMA
  quick_check` at ViewModel init before the first reads; on failure it closes+deletes the DB
  (content is re-syncable) and surfaces a notice on Home. SQLite's journal already rolls back
  torn writes from a crash/force-stop/reboot, so this is the belt-and-suspenders layer. Every
  article import (live and package) upserts author+article inside `db.withTransaction {}` so a
  kill mid-store never leaves a half-written pair. Verified on Redmi 8: force-stop mid-sync and
  a full device reboot both left the DB intact (70 articles, no reset notice).
- **Sync author filter** (2026-07-06): Settings "Sync all from" has an ExposedDropdownMenu of
  subscribed authors (All authors + DB authors by slug→name); passes KEY_AUTHOR to the worker.
  Live mode with a slug skips the home feed and syncs only that project; local mode filters
  packages by authorSlug. `startSync(sinceDate, authorSlug)`.
- **Sync** (live since 2026-07-06): SponsrSyncWorker has two modes. MODE_LIVE (default when
  the SESS cookie exists) runs worker/LiveSync.kt: HttpURLConnection with the WebView session
  cookie, home feed __NEXT_DATA__ `props.pageProps.posts[]` → subscribed projects (deduped by
  project_id; DB authors as fallback), author page `props.pageProps.posts.list[]` (dict with
  {total,list,page,limit}; article URL built as sponsr.ru/<slug>/<id>/), article pages parsed
  like python parse_articles.py (post.text dict first), JSoup-cleaned, upserted. Rate limits:
  1.2-1.8s sleep before EVERY request, ≤40 requests/run, ≤5 new articles/author/run; paywalled
  posts are never fetched/stored; 401/403 or /auth/ redirect → "Session expired" failure.
  MODE_LOCAL = adb-pushed package import (unchanged). Daily periodic auto-sync
  ("sponsr_auto_sync", NetworkType.CONNECTED, initialDelay 24h!) when Automatic downloads is on;
  KEEP policy at app start, UPDATE only from the toggle — without the initial delay the first
  periodic run fires immediately and doubles a manual sync.

## Current bugs (device test, 2026-05-18)

| # | Screen | Bug | Severity | Status |
|---|--------|-----|----------|--------|
| B1 | Home | "Authorized" chip does not reflect actual auth state | HIGH | **FIXED 2026-07-03** |
| B2 | Settings → Login | WebView does not auto-close after login (Captcha not always triggered) | MEDIUM | **FIXED 2026-07-03** |
| B3 | Settings → Sync | Sync does nothing — no samples pushed to device | HIGH | **FIXED 2026-07-03** |
| B4 | Settings | "Automatic downloads" switch not wired to storage | LOW | **FIXED 2026-07-06** (DataStore) |
| B5 | Settings | "Page navigation hints" switch not wired to storage | LOW | **FIXED 2026-07-06** (DataStore; gates reader tap tints + nav hints) |

## Auth implementation (B1/B2 fixes)

- Logged-in state = presence of the **`SESS`** cookie (httpOnly, `.sponsr.ru`, ~1yr) in
  CookieManager: `hasSponsrSession()` in LoginScreen.kt. Analytics cookies (`_ym_*`, `tmr_*`)
  exist even for anonymous visitors — never use them as a signal.
- B2 root cause: Sponsr is a Next.js SPA — post-login redirects are client-side and never fire
  `onPageFinished`. Detection now uses `doUpdateVisitedHistory` + SESS check, plus a manual
  **Done** button. The WebView is created once inside `remember {}` (the old code re-created
  it on every recomposition).
- ViewModel `refreshAuthState()` re-reads the cookie on start and when LoginScreen closes.

## Room CASCADE data-loss trap (fixed 2026-07-03)

`@Insert(onConflict = REPLACE)` on authors/articles does SQLite INSERT OR REPLACE, which
DELETEs the old row → FK `onDelete = CASCADE` silently wiped all of the author's articles on
every sync (20 imported → 3 survived), and re-syncing an article would wipe its bookmarks and
reading progress. Both DAOs now use `@Upsert`. Never use REPLACE on FK-parent tables here.

B3 root causes (all fixed): push went to /data/local/tmp instead of the app external
files dir; worker expected `latest_article.html` but collector writes `latest-article.html`;
worker Gson classes lacked @SerializedName for the snake_case JSON; worker resolved author
dirs from URL slugs while the collector names them by slugified display name. The worker now
scans `authors/*/latest_article/article_candidate.json` directly, returns Result.failure with
a human-readable message (shown in Home/Settings via getWorkInfosForUniqueWorkFlow), and the
ViewModel reloads lists automatically on sync success.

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
