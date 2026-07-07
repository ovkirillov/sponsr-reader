"""
parse_articles.py — Phase 3 parser pipeline for SponsrReader.

Turns raw captured article pages into normalized article packages the Android
app can import directly:

  samples/sponsr_*/parsed/
    index.json                  — list of package summaries
    <post_id>/
      article.json              — normalized metadata + plain text
      content.html              — cleaned article body only
      assets/<sha1>.<ext>       — downloaded body/cover images (with --assets)

Extraction follows python/parser_rules.json (audited over the sample corpus):
__NEXT_DATA__ JSON first, og:/JSON-LD meta second, DOM class prefixes last.

Usage:
  python python/parse_articles.py                    # newest samples/sponsr_*
  python python/parse_articles.py samples/sponsr_X   # specific dir
  python python/parse_articles.py --assets           # also download images
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import urllib.request
from dataclasses import asdict, dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from urllib.parse import urljoin, urlparse

from bs4 import BeautifulSoup

RULES_PATH = Path(__file__).parent / "parser_rules.json"
NEXT_DATA_RE = re.compile(
    r'<script id="__NEXT_DATA__" type="application/json"[^>]*>(.*?)</script>', re.S
)
BASE_URL = "https://sponsr.ru/"
ASSET_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) SponsrReader-private-collector"

# Tags/attributes that must never survive cleaning
STRIP_TAGS = ["script", "style", "link", "noscript", "form", "input", "button"]
STRIP_ATTR_RE = re.compile(r"^on[a-z]+$")  # onclick etc.


@dataclass
class ParsedArticle:
    post_id: str
    title: str
    published_at: str | None
    captured_at: str | None
    source_url: str
    author_name: str
    author_url: str
    author_slug: str
    content_type: str | None
    available: bool
    cover_image: str | None
    images: list[str] = field(default_factory=list)
    plain_text: str = ""
    body_html: str = ""  # not serialized into article.json; stored as content.html


def load_rules() -> dict:
    return json.loads(RULES_PATH.read_text(encoding="utf-8"))


def get_path(data: dict, dotted: str):
    cur = data
    for part in dotted.split("."):
        if not isinstance(cur, dict):
            return None
        cur = cur.get(part)
    return cur


def latest_samples_dir() -> Path | None:
    base = Path("samples")
    if not base.is_dir():
        return None
    dirs = sorted(
        (p for p in base.iterdir() if p.is_dir() and p.name.startswith("sponsr_")),
        key=lambda p: p.name,
    )
    return dirs[-1] if dirs else None


def url_slug(url: str) -> str:
    return url.rstrip("/").rsplit("/", 1)[-1][:120]


# ---------------------------------------------------------------- extraction

def extract(html: str, rules: dict, source_url: str) -> ParsedArticle | None:
    """Extract fields using the audited source priority. Returns None for non-article pages."""
    soup = BeautifulSoup(html, "lxml")
    nd_fields = rules["next_data"]["fields"]

    next_data = None
    m = NEXT_DATA_RE.search(html)
    if m:
        try:
            next_data = json.loads(m.group(1))
        except json.JSONDecodeError:
            next_data = None

    post_id = title = published_at = author_name = author_url = None
    content_type = cover_image = None
    available = True
    body_html = ""
    images: list[str] = []

    if next_data:
        post_id = get_path(next_data, nd_fields["post_id"])
        title = get_path(next_data, nd_fields["title"])
        published_at = get_path(next_data, nd_fields["published_at"])
        content_type = get_path(next_data, nd_fields["content_type"])
        author_name = get_path(next_data, nd_fields["author_name"])
        author_url = get_path(next_data, nd_fields["author_url"])
        cover_image = get_path(next_data, nd_fields["cover_image"])
        avail = get_path(next_data, rules["page_classification"]["is_available"]["path"])
        available = avail is not False

        # post.text.text is the complete body (video posts include the embed there,
        # which formatedBreakPost drops); formatedBreakPost is the fallback.
        raw = get_path(next_data, nd_fields["body_html_raw_json"])
        if isinstance(raw, str) and raw.strip():
            try:
                raw = json.loads(raw)
            except json.JSONDecodeError:
                raw = None
        if isinstance(raw, dict) and isinstance(raw.get("text"), str) and raw["text"].strip():
            body_html = raw["text"]
        else:
            chunks = get_path(next_data, nd_fields["body_html_chunks"])
            if isinstance(chunks, list):
                body_html = "".join(c for c in chunks if isinstance(c, str))

        nd_images = get_path(next_data, nd_fields["images"])
        if isinstance(nd_images, list):
            images += [s for s in nd_images if isinstance(s, str)]

    # Meta fallbacks
    def meta(prop: str) -> str | None:
        tag = soup.find("meta", attrs={"property": prop})
        return tag.get("content") if tag else None

    if not post_id and meta("og:type") != "article":
        return None  # not an article page at all
    if not title and meta("og:title"):
        title = meta("og:title").split(" | ")[0].strip()
    if not published_at:
        published_at = meta("article:published_time")
    if not cover_image:
        cover_image = meta("og:image")

    if not (author_name and author_url):
        for script in soup.find_all("script", attrs={"type": "application/ld+json"}):
            try:
                ld = json.loads(script.string or "")
            except (json.JSONDecodeError, TypeError):
                continue
            if isinstance(ld, dict) and ld.get("@type") == "BlogPosting":
                author = ld.get("author") or {}
                author_name = author_name or author.get("name")
                author_url = author_url or author.get("url")

    # DOM fallbacks
    dom = rules["dom_fallback"]
    if not title:
        el = soup.select_one(dom["title"])
        title = el.get_text(" ", strip=True) if el else None
    if not body_html:
        el = soup.select_one(dom["body_html"])
        if el:
            body_html = str(el)

    if not post_id:
        m_id = re.search(r"sponsr\.ru/[a-z0-9_-]+/(\d+)", source_url)
        post_id = m_id.group(1) if m_id else None
    if not (post_id and title):
        return None

    if author_url and not author_url.startswith("http"):
        author_url = urljoin(BASE_URL, author_url.strip("/") + "/")
    if cover_image and not cover_image.startswith("http"):
        cover_image = urljoin("https://media.sponsr.ru/", cover_image.lstrip("/"))

    return ParsedArticle(
        post_id=str(post_id),
        title=str(title),
        published_at=published_at,
        captured_at=None,
        source_url=source_url,
        author_name=str(author_name or ""),
        author_url=str(author_url or ""),
        author_slug=url_slug(author_url) if author_url else "",
        content_type=content_type if isinstance(content_type, str) else None,
        available=available,
        cover_image=cover_image,
        images=images,
        body_html=body_html,
    )


# ------------------------------------------------------------------ cleaning

def clean_body(body_html: str, article_url: str = "", cover_url: str | None = None) -> BeautifulSoup:
    """Sanitize the extracted body: drop scripts/handlers, absolutize media URLs.

    Video iframes (kinescope etc.) render "Access denied" offline (referer check), so each
    becomes a tappable card — poster thumbnail + "Watch video online" — linking to the
    article page on sponsr.ru where it plays in the user's session.
    """
    soup = BeautifulSoup(body_html, "lxml")
    for tag in soup.find_all(STRIP_TAGS):
        tag.decompose()
    for iframe in soup.find_all("iframe"):
        para = soup.new_tag("p")
        para["class"] = "video-wrap"
        anchor = soup.new_tag("a", href=article_url or (iframe.get("src") or ""))
        anchor["class"] = "video-link"
        if cover_url:
            img = soup.new_tag("img", src=cover_url)
            img["alt"] = "video"
            anchor.append(img)
        label = soup.new_tag("span")
        label["class"] = "video-label"
        label.string = "▶ Watch video online"
        anchor.append(label)
        para.append(anchor)
        wrapper = iframe.find_parent("div", class_="post-video")
        (wrapper or iframe).replace_with(para)
    for tag in soup.find_all(True):
        for attr in list(tag.attrs):
            if STRIP_ATTR_RE.match(attr) or attr == "contenteditable":
                del tag[attr]
    for img in soup.find_all("img", src=True):
        if not img["src"].startswith(("http://", "https://", "data:")):
            img["src"] = urljoin("https://media.sponsr.ru/", img["src"].lstrip("/"))
    return soup


def body_fragment(soup: BeautifulSoup) -> str:
    """Inner HTML of the parsed fragment without the html/body wrapper lxml adds."""
    body = soup.body or soup
    return "".join(str(c) for c in body.children).strip()


# -------------------------------------------------------------------- assets

def download_assets(article: ParsedArticle, body_soup: BeautifulSoup, package_dir: Path) -> int:
    """Download body images + cover into assets/, rewrite srcs to relative paths."""
    assets_dir = package_dir / "assets"
    downloaded = 0

    def fetch(url: str) -> str | None:
        ext = Path(urlparse(url).path).suffix.lower() or ".jpg"
        if ext not in (".jpg", ".jpeg", ".png", ".gif", ".webp", ".svg", ".avif"):
            ext = ".jpg"
        name = hashlib.sha1(url.encode()).hexdigest()[:16] + ext
        target = assets_dir / name
        if not target.exists():
            req = urllib.request.Request(url, headers={"User-Agent": ASSET_USER_AGENT})
            try:
                with urllib.request.urlopen(req, timeout=30) as resp:
                    data = resp.read()
            except Exception as exc:
                print(f"    asset failed {url}: {exc}", file=sys.stderr)
                return None
            assets_dir.mkdir(parents=True, exist_ok=True)
            target.write_bytes(data)
        return f"assets/{name}"

    for img in body_soup.find_all("img", src=True):
        if img["src"].startswith("data:"):
            continue
        local = fetch(img["src"])
        if local:
            img["src"] = local
            downloaded += 1
    if article.cover_image:
        local = fetch(article.cover_image)
        if local:
            article.cover_image = local
            downloaded += 1
    return downloaded


# ------------------------------------------------------------------ pipeline

def parse_samples_dir(samples_dir: Path, with_assets: bool = False, force: bool = False) -> dict:
    rules = load_rules()
    parsed_root = samples_dir / "parsed"
    index: list[dict] = []
    stats = {"parsed": 0, "paywalled": 0, "not_article": 0, "skipped_existing": 0, "assets": 0}
    seen: set[str] = set()

    for candidate_file in sorted(samples_dir.glob("authors/*/latest_article/article_candidate.json")):
        article_dir = candidate_file.parent
        html_files = sorted(article_dir.glob("*.html"))
        if not html_files:
            continue
        candidate = json.loads(candidate_file.read_text(encoding="utf-8"))
        source_url = candidate.get("article_url") or ""

        article = extract(html_files[0].read_text(encoding="utf-8"), rules, source_url)
        if article is None:
            stats["not_article"] += 1
            continue
        if article.post_id in seen:
            continue
        seen.add(article.post_id)

        meta_file = article_dir / (html_files[0].stem + ".metadata.json")
        if meta_file.exists():
            try:
                article.captured_at = json.loads(meta_file.read_text(encoding="utf-8")).get("captured_at")
            except json.JSONDecodeError:
                pass

        if not article.available:
            stats["paywalled"] += 1
            continue

        package_dir = parsed_root / article.post_id
        if package_dir.joinpath("article.json").exists() and not force:
            stats["skipped_existing"] += 1
            index.append(json.loads(package_dir.joinpath("article.json").read_text(encoding="utf-8")))
            continue

        body_soup = clean_body(article.body_html, article.source_url, article.cover_image)
        if with_assets:
            stats["assets"] += download_assets(article, body_soup, package_dir)
        article.plain_text = body_soup.get_text(" ", strip=True)
        content_html = body_fragment(body_soup)

        package_dir.mkdir(parents=True, exist_ok=True)
        record = asdict(article)
        record.pop("body_html")
        package_dir.joinpath("article.json").write_text(
            json.dumps(record, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        package_dir.joinpath("content.html").write_text(content_html, encoding="utf-8")
        index.append(record)
        stats["parsed"] += 1

    parsed_root.mkdir(parents=True, exist_ok=True)
    parsed_root.joinpath("index.json").write_text(
        json.dumps({
            "generated_at": datetime.now(timezone.utc).isoformat(),
            "articles": [
                {k: r[k] for k in ("post_id", "title", "published_at", "captured_at",
                                   "author_name", "author_url", "author_slug", "source_url")}
                for r in index
            ],
        }, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )
    return stats


def main() -> None:
    parser = argparse.ArgumentParser(description="Parse captured Sponsr pages into normalized article packages")
    parser.add_argument("samples_dir", nargs="?", default=None)
    parser.add_argument("--assets", action="store_true", help="Download body/cover images into assets/")
    parser.add_argument("--force", action="store_true", help="Re-parse packages that already exist")
    args = parser.parse_args()

    samples_dir = Path(args.samples_dir) if args.samples_dir else latest_samples_dir()
    if samples_dir is None or not samples_dir.is_dir():
        print("Samples dir not found", file=sys.stderr)
        raise SystemExit(1)

    stats = parse_samples_dir(samples_dir, with_assets=args.assets, force=args.force)
    print(json.dumps({"samples_dir": str(samples_dir), **stats}, ensure_ascii=False))


if __name__ == "__main__":
    main()
