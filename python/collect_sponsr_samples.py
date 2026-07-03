"""
collect_sponsr_samples.py
Private sample-input collector for the user's own Sponsr account.
Do not bypass access controls. Uses visible browser with manual login flow
to satisfy Yandex SmartCaptcha (invisible/behavioral). Persists sessions
via Playwright storage_state.json for reuse.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import time
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import urljoin, urlparse

from bs4 import BeautifulSoup
from playwright.sync_api import sync_playwright, Page, BrowserContext, TimeoutError as PlaywrightTimeoutError
from rich.console import Console
from slugify import slugify

BASE_URL = "https://sponsr.ru/"
SESSION_DIR = Path("sessions").resolve()
LATEST_SESSION = SESSION_DIR / "latest" / "storage_state.json"
# App reads getExternalFilesDir(null)/samples/sponsr_*/ — world-writable via adb on Android 10.
DEVICE_SAMPLES_DIR = "/sdcard/Android/data/com.sponsr.reader/files/samples"
console = Console()


@dataclass
class CapturedPage:
    kind: str
    url: str
    final_url: str
    title: str
    html_path: str
    screenshot_path: str | None
    captured_at: str


@dataclass
class Subscription:
    author_name: str
    author_url: str
    evidence: str


@dataclass
class ArticleCandidate:
    author_name: str
    author_url: str
    article_title: str
    article_url: str
    evidence: str


def now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def write_json(path: Path, data) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")


def capture_page(page: Page, out_dir: Path, kind: str, name: str, screenshot: bool = True) -> CapturedPage:
    out_dir.mkdir(parents=True, exist_ok=True)
    slug = slugify(name) or "page"
    html_path = out_dir / f"{slug}.html"
    png_path = out_dir / f"{slug}.png"
    html_path.write_text(page.content(), encoding="utf-8")
    shot = None
    if screenshot:
        try:
            page.screenshot(path=str(png_path), full_page=True)
            shot = str(png_path)
        except Exception as exc:
            console.print(f"[yellow]Screenshot failed for {page.url}: {exc}[/yellow]")
    rec = CapturedPage(
        kind=kind,
        url=page.url,
        final_url=page.url,
        title=page.title(),
        html_path=str(html_path),
        screenshot_path=shot,
        captured_at=now_iso(),
    )
    write_json(out_dir / f"{slug}.metadata.json", asdict(rec))
    return rec


def validate_session(page: Page, session_path: Path) -> bool:
    """Return True if the saved session is still valid (user is authenticated)."""
    if not session_path.exists():
        return False
    try:
        page.goto(BASE_URL, wait_until="domcontentloaded")
        page.wait_for_load_state("networkidle", timeout=15000)
        login_indicators = ["Войти", "Вход", "Sign in", "/auth/signin/"]
        for indicator in login_indicators:
            try:
                if page.get_by_text(indicator, exact=False).count() > 0:
                    console.print("[yellow]Session expired — login button detected.[/yellow]")
                    return False
            except Exception:
                continue
        return True
    except Exception as exc:
        console.print(f"[yellow]Session validation failed: {exc}[/yellow]")
        return False


def check_cookie_expiry(session_path: Path) -> None:
    """Parse cookies and warn if close to expiry."""
    if not session_path.exists():
        return
    try:
        state = json.loads(session_path.read_text(encoding="utf-8"))
        now = datetime.now(timezone.utc)
        for cookie in state.get("cookies", []):
            expires = cookie.get("expires")
            if expires and isinstance(expires, (int, float)):
                expiry = datetime.fromtimestamp(expires, tz=timezone.utc)
                days_left = (expiry - now).days
                if days_left < 3:
                    console.print(f"[red]Warning: session cookie expires in {days_left} days![/red]")
    except Exception:
        pass


def ensure_authenticated(page: Page, context: BrowserContext, session_path: Path) -> None:
    """Open visible browser for manual login (satisfies Yandex SmartCaptcha)."""
    console.print("[blue]Opening Sponsr.ru sign-in page in visible browser...[/blue]")
    console.print("[bold]Complete login manually in the browser window (captcha will show naturally).[/bold]")
    console.print("[bold]After the page shows your authenticated account/feed, type 'done' and press Enter:[/bold]")
    try:
        page.goto(urljoin(BASE_URL, "/auth/signin/"), wait_until="domcontentloaded", timeout=60000)
    except Exception:
        page.goto(BASE_URL, wait_until="domcontentloaded", timeout=60000)
    while True:
        try:
            line = input().strip().lower()
            if line == "done":
                break
        except (EOFError, KeyboardInterrupt):
            break
    context.storage_state(path=str(session_path))
    # Also copy to shared sessions/latest/
    LATEST_SESSION.parent.mkdir(parents=True, exist_ok=True)
    if session_path != LATEST_SESSION:
        from shutil import copy2
        copy2(str(session_path), str(LATEST_SESSION))
    console.print("[green]Session saved.[/green]")


def find_adb() -> str | None:
    from shutil import which
    found = which("adb")
    if found:
        return found
    local = os.environ.get("LOCALAPPDATA")
    if local:
        candidate = Path(local) / "Android" / "Sdk" / "platform-tools" / "adb.exe"
        if candidate.exists():
            return str(candidate)
    return None


def push_to_device(sample_root: Path, device_id: str | None) -> bool:
    """Push a samples dir into the app's external files dir on the device.

    The session/ subfolder (browser cookies) is never pushed.
    """
    adb_exe = find_adb()
    if not adb_exe:
        console.print("[red]adb not found (PATH or %LOCALAPPDATA%\\Android\\Sdk\\platform-tools).[/red]")
        return False
    adb = [adb_exe] + (["-s", device_id] if device_id else [])
    dest = f"{DEVICE_SAMPLES_DIR}/{sample_root.name}"
    parsed_dir = sample_root / "parsed"
    if parsed_dir.joinpath("index.json").exists():
        # Normalized packages are all the app needs — skip raw pages/screenshots
        items = [parsed_dir] + [p for p in [sample_root / "manifest.json"] if p.exists()]
    else:
        items = [p for p in sample_root.iterdir() if p.name != "session"]
    if not items:
        console.print(f"[red]Nothing to push in {sample_root}[/red]")
        return False
    console.print(f"[blue]Pushing {sample_root.name} -> {dest}[/blue]")
    try:
        subprocess.run(adb + ["shell", "mkdir", "-p", dest], check=True)
        for item in items:
            subprocess.run(adb + ["push", str(item), dest + "/"], check=True)
        console.print(f"[green]Samples pushed to {dest}[/green]")
        return True
    except subprocess.CalledProcessError as exc:
        console.print(f"[red]ADB push failed: {exc}[/red]")
        console.print("[yellow]Is the device connected and USB debugging authorized? Is the app installed?[/yellow]")
    return False


def latest_local_samples_dir() -> Path | None:
    base = Path("samples")
    if not base.is_dir():
        return None
    dirs = sorted((p for p in base.iterdir() if p.is_dir() and p.name.startswith("sponsr_")), key=lambda p: p.name)
    return dirs[-1] if dirs else None


def same_site(url: str) -> bool:
    try:
        return urlparse(url).netloc.endswith("sponsr.ru")
    except Exception:
        return False


def score_author_link(text: str, href: str) -> int:
    href_l = href.lower()
    text_l = text.lower()
    score = 0
    if href_l.startswith("/") or "sponsr.ru" in href_l:
        score += 1
    if re.search(r"/[a-z0-9_\-]+/?$", href_l):
        score += 2
    if any(w in text_l for w in ["автор", "подпис", "author", "subscription"]):
        score += 1
    if any(bad in href_l for bad in ["/login", "/auth", "/settings", "/support", "/pay", "/logout"]):
        score -= 5
    return score


def discover_subscriptions(page: Page) -> list[Subscription]:
    soup = BeautifulSoup(page.content(), "lxml")
    found: dict[str, Subscription] = {}
    for a in soup.find_all("a", href=True):
        text = " ".join(a.get_text(" ", strip=True).split())
        href = urljoin(BASE_URL, a["href"])
        if not text or not same_site(href):
            continue
        score = score_author_link(text, href)
        if score >= 2:
            key = href.rstrip("/")
            found.setdefault(key, Subscription(author_name=text[:120], author_url=key + "/", evidence=f"score={score}"))
    return sorted(found.values(), key=lambda x: x.author_name.lower())


def score_article_link(text: str, href: str) -> int:
    href_l = href.lower()
    score = 0
    if same_site(href):
        score += 1
    if len(text) > 20:
        score += 2
    if re.search(r"/\d+", href_l):
        score += 2
    if any(word in href_l for word in ["post", "posts", "article", "read"]):
        score += 2
    if any(bad in href_l for bad in ["comment", "login", "auth", "settings", "pay"]):
        score -= 4
    return score


def find_latest_article_for_author(page: Page, sub: Subscription) -> ArticleCandidate | None:
    page.goto(sub.author_url, wait_until="domcontentloaded")
    page.wait_for_load_state("networkidle", timeout=20000)
    soup = BeautifulSoup(page.content(), "lxml")
    candidates = []
    for a in soup.find_all("a", href=True):
        text = " ".join(a.get_text(" ", strip=True).split())
        href = urljoin(sub.author_url, a["href"])
        if not text or not same_site(href):
            continue
        score = score_article_link(text, href)
        if score >= 3:
            candidates.append((score, text[:180], href.rstrip("/") + "/"))
    if not candidates:
        return None
    candidates.sort(key=lambda x: x[0], reverse=True)
    score, title, href = candidates[0]
    return ArticleCandidate(sub.author_name, sub.author_url, title, href, f"score={score}")


def parse_page_date(soup: BeautifulSoup) -> datetime | None:
    for candidate in soup.find_all(["time", "span", "div"]):
        for attr in ["datetime", "data-date", "data-published", "data-created"]:
            val = candidate.get(attr)
            if val:
                try:
                    return datetime.fromisoformat(val.replace("Z", "+00:00"))
                except ValueError:
                    pass
        text = candidate.get_text(strip=True)
        for fmt in ["%Y-%m-%d", "%d.%m.%Y", "%Y/%m/%d", "%d %b %Y", "%Y-%m-%dT%H:%M:%S"]:
            try:
                return datetime.strptime(text[:10], fmt).replace(tzinfo=timezone.utc)
            except ValueError:
                pass
    return None


def main() -> None:
    parser = argparse.ArgumentParser(description="Collect sample HTML from Sponsr.ru for offline reader development")
    parser.add_argument("--out", default=None, help="Output directory (default: samples/sponsr_YYYYMMDD_HHMMSS/)")
    parser.add_argument("--headless", action="store_true", help="Run browser headless (not recommended)")
    parser.add_argument("--no-reuse-session", action="store_true", help="Force re-login even if saved session exists")
    parser.add_argument("--max-authors", type=int, default=0, help="Max authors to process (0 = all)")
    parser.add_argument("--since", default=None, help="Only capture articles published on or after this date (YYYY-MM-DD)")
    parser.add_argument("--push-device", nargs="?", const=True, default=False,
                        help="Push samples to Android device via ADB. Optionally specify device ID.")
    parser.add_argument("--push-only", nargs="?", const="latest", default=None, metavar="DIR",
                        help="Skip collection; push an existing samples dir to the device "
                             "(default: newest samples/sponsr_*). Combine with --push-device ID to pick a device.")
    parser.add_argument("--no-parse", action="store_true",
                        help="Skip the parse step after collection (raw samples only)")
    args = parser.parse_args()

    device_id = args.push_device if isinstance(args.push_device, str) else None

    if args.push_only:
        src = latest_local_samples_dir() if args.push_only == "latest" else Path(args.push_only)
        if src is None or not src.is_dir():
            console.print(f"[red]Samples dir not found: {args.push_only}[/red]")
            raise SystemExit(1)
        raise SystemExit(0 if push_to_device(src.resolve(), device_id) else 1)

    root = Path(args.out or f"samples/sponsr_{datetime.now().strftime('%Y%m%d_%H%M%S')}").resolve()
    root.mkdir(parents=True, exist_ok=True)
    session_path = root / "session" / "storage_state.json"
    session_path.parent.mkdir(parents=True, exist_ok=True)

    console.print("[bold]SponsrReader Sample Collector[/bold]")
    console.print(f"Output: {root}")
    # Login is always completed manually in the visible browser (Yandex SmartCaptcha);
    # credentials are never collected or auto-filled.

    since_date: datetime | None = None
    if args.since:
        try:
            since_date = datetime.strptime(args.since, "%Y-%m-%d").replace(tzinfo=timezone.utc)
            console.print(f"[blue]Only capturing articles published since {args.since}[/blue]")
        except ValueError:
            console.print(f"[red]Invalid --since date format: {args.since}. Use YYYY-MM-DD.[/red]")

    with sync_playwright() as p:
        browser = p.chromium.launch(headless=args.headless)
        session_valid = False

        # Try to reuse session (default behavior)
        if not args.no_reuse_session:
            session_source = LATEST_SESSION if LATEST_SESSION.exists() else session_path
            if session_source.exists():
                console.print("[blue]Validating saved session...[/blue]")
                test_ctx = browser.new_context(storage_state=str(session_source))
                test_page = test_ctx.new_page()
                session_valid = validate_session(test_page, session_source)
                if session_valid:
                    check_cookie_expiry(session_source)
                    console.print("[green]Session valid. Reusing.[/green]")
                test_ctx.close()

        if session_valid:
            session_source = LATEST_SESSION if LATEST_SESSION.exists() else session_path
            context = browser.new_context(storage_state=str(session_source))
            page = context.new_page()
        else:
            if args.no_reuse_session:
                console.print("[yellow]--no-reuse-session: forcing re-login[/yellow]")
            context = browser.new_context()
            page = context.new_page()
            ensure_authenticated(page, context, session_path)

        page.goto(BASE_URL, wait_until="domcontentloaded")
        page.wait_for_load_state("networkidle", timeout=20000)
        capture_page(page, root / "00_authenticated_home", "authenticated_home", "home")

        subscriptions = discover_subscriptions(page)
        write_json(root / "subscriptions.json", [asdict(s) for s in subscriptions])
        console.print(f"[green]Discovered {len(subscriptions)} possible subscriptions[/green]")

        if args.max_authors > 0:
            subscriptions = subscriptions[:args.max_authors]
            console.print(f"[yellow]Limiting to {args.max_authors} authors (--max-authors)[/yellow]")

        articles: list[ArticleCandidate] = []
        for idx, sub in enumerate(subscriptions, start=1):
            safe_author = slugify(sub.author_name)[:80] or f"author_{idx}"
            author_dir = root / "authors" / safe_author
            console.print(f"[{idx}/{len(subscriptions)}] Processing: {sub.author_name}")
            try:
                candidate = find_latest_article_for_author(page, sub)
                capture_page(page, author_dir / "author_page", "author_page", "author")
                if not candidate:
                    console.print(f"[yellow]  No article found for {sub.author_name}[/yellow]")
                    continue
                page.goto(candidate.article_url, wait_until="domcontentloaded")
                page.wait_for_load_state("networkidle", timeout=25000)
                if since_date:
                    soup = BeautifulSoup(page.content(), "lxml")
                    pub_date = parse_page_date(soup)
                    if pub_date and pub_date < since_date:
                        console.print(f"[yellow]  Skipping old article: {candidate.article_title[:60]} ({pub_date.date()})[/yellow]")
                        continue
                articles.append(candidate)
                console.print(f"  Article: {candidate.article_title[:80]}")
                capture_page(page, author_dir / "latest_article", "article", "latest_article")
                write_json(author_dir / "latest_article" / "article_candidate.json", asdict(candidate))
                time.sleep(1.0)
            except PlaywrightTimeoutError:
                console.print(f"[yellow]  Timeout while processing {sub.author_name}[/yellow]")
            except Exception as exc:
                console.print(f"[red]  Failed {sub.author_name}: {exc}[/red]")

        write_json(root / "articles_index.json", [asdict(a) for a in articles])
        write_json(root / "manifest.json", {
            "created_at": now_iso(),
            "base_url": BASE_URL,
            "subscriptions_count": len(subscriptions),
            "articles_count": len(articles),
            "notes": "Private authenticated samples for parser/app development. Do not redistribute.",
        })
        context.close()
        browser.close()

    console.print(f"[bold green]Done.[/bold green] Samples stored in: {root}")
    console.print(f"  Subscriptions: {len(subscriptions)}")
    console.print(f"  Articles captured: {len(articles)}")

    if not args.no_parse:
        console.print("[blue]Parsing captured pages into normalized packages...[/blue]")
        try:
            from parse_articles import parse_samples_dir
            stats = parse_samples_dir(root, with_assets=True)
            console.print(f"[green]Parsed: {stats['parsed']} articles, "
                          f"{stats['paywalled']} paywalled, {stats['assets']} assets[/green]")
        except Exception as exc:
            console.print(f"[red]Parser failed: {exc}. Raw samples are intact; "
                          f"run python/parse_articles.py manually.[/red]")

    if args.push_device:
        push_to_device(root, device_id)


if __name__ == "__main__":
    main()
