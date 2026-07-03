"""
audit_selectors.py — Phase 2 selector audit for SponsrReader.

Runs every extraction rule over the captured article samples and reports
per-field coverage, so parser_rules.json is backed by measured data instead
of guesses.

Extraction sources, in priority order:
  1. __NEXT_DATA__ JSON blob (Next.js page props) — structured post/project data
  2. og:* / article:* meta tags and JSON-LD BlogPosting
  3. DOM class-prefix selectors (CSS-module hashes stripped, e.g. postFull_title__3s072)

Usage:
  python python/audit_selectors.py [samples_dir]      # default: newest samples/sponsr_*
  python python/audit_selectors.py --write-rules      # also write python/parser_rules.json
"""

from __future__ import annotations

import argparse
import json
import re
import sys
from datetime import datetime, timezone
from pathlib import Path

from bs4 import BeautifulSoup

FIELDS = ["post_id", "title", "published_at", "author_name", "author_url", "body_html", "images"]

NEXT_DATA_RE = re.compile(
    r'<script id="__NEXT_DATA__" type="application/json"[^>]*>(.*?)</script>', re.S
)


def latest_samples_dir() -> Path | None:
    base = Path("samples")
    if not base.is_dir():
        return None
    dirs = sorted(
        (p for p in base.iterdir() if p.is_dir() and p.name.startswith("sponsr_")),
        key=lambda p: p.name,
    )
    return dirs[-1] if dirs else None


def parse_next_data(html: str) -> dict | None:
    m = NEXT_DATA_RE.search(html)
    if not m:
        return None
    try:
        return json.loads(m.group(1))
    except json.JSONDecodeError:
        return None


def extract_from_next_data(data: dict) -> dict:
    """Primary source: structured page props embedded by Next.js."""
    out: dict = {}
    props = (data.get("props") or {}).get("pageProps") or {}
    post = props.get("post") or {}
    project = props.get("project") or {}

    if post.get("id"):
        out["post_id"] = str(post["id"])
    if post.get("title"):
        out["title"] = post["title"]
    if post.get("date"):
        out["published_at"] = post["date"]
    if project.get("project_title"):
        out["author_name"] = project["project_title"]
    if project.get("project_url"):
        out["author_url"] = project["project_url"]

    # Body: post.text is {"post_id", "text", "titleSearch", "textSearch", "ts"}
    # (dict, or the same as a JSON string) and holds the COMPLETE body html;
    # formatedBreakPost drops video embeds, so it is only the fallback.
    raw = post.get("text")
    if isinstance(raw, str) and raw.strip():
        try:
            raw = json.loads(raw)
        except json.JSONDecodeError:
            raw = None
    if isinstance(raw, dict) and isinstance(raw.get("text"), str) and raw["text"].strip():
        out["body_html"] = raw["text"]
    else:
        chunks = props.get("formatedBreakPost")
        if isinstance(chunks, list) and any(isinstance(c, str) and c.strip() for c in chunks):
            out["body_html"] = "".join(c for c in chunks if isinstance(c, str))

    images = []
    if post.get("image"):
        images.append(post["image"])
    for src in props.get("imagesSrcs") or []:
        if isinstance(src, str):
            images.append(src)
    if images:
        out["images"] = images

    out["_available"] = props.get("available")
    out["_is_post_page"] = bool(post.get("id"))
    return out


def extract_from_meta(soup: BeautifulSoup) -> dict:
    """Fallback 1: og:/article: meta tags + JSON-LD."""
    out: dict = {}

    def meta(prop: str) -> str | None:
        tag = soup.find("meta", attrs={"property": prop})
        return tag.get("content") if tag else None

    og_type = meta("og:type")
    out["_is_post_page"] = og_type == "article"
    if meta("og:title"):
        # og:title is "Title | Author | Sponsr" — keep the first part
        out["title"] = meta("og:title").split(" | ")[0].strip()
    if meta("article:published_time"):
        out["published_at"] = meta("article:published_time")
    if meta("og:image"):
        out["images"] = [meta("og:image")]

    for script in soup.find_all("script", attrs={"type": "application/ld+json"}):
        try:
            ld = json.loads(script.string or "")
        except (json.JSONDecodeError, TypeError):
            continue
        if isinstance(ld, dict) and ld.get("@type") == "BlogPosting":
            out.setdefault("title", ld.get("headline"))
            out.setdefault("published_at", ld.get("datePublished"))
            author = ld.get("author") or {}
            if author.get("name"):
                out["author_name"] = author["name"]
            if author.get("url"):
                out["author_url"] = author["url"]
    return {k: v for k, v in out.items() if v is not None}


# CSS-module class prefixes (hash suffixes stripped). Matched via [class*=prefix].
DOM_SELECTORS = {
    "title": ["postFull_title"],
    "published_at": ["PostSecondHeader_date"],
    "body_html": ["postFull_postText"],
    "author_name": ["projectHeader_root"],
}


def extract_from_dom(soup: BeautifulSoup) -> dict:
    """Fallback 2: class-prefix DOM selectors."""
    out: dict = {}
    for field, prefixes in DOM_SELECTORS.items():
        for prefix in prefixes:
            el = soup.select_one(f'[class*="{prefix}"]')
            if el is None:
                continue
            if field == "body_html":
                out[field] = str(el)
            else:
                text = el.get_text(" ", strip=True)
                if text:
                    out[field] = text
            break
    imgs = []
    body = soup.select_one('[class*="postFull_postText"]')
    if body:
        imgs = [img["src"] for img in body.find_all("img", src=True)]
    if imgs:
        out["images"] = imgs
    return out


def audit(samples_dir: Path) -> dict:
    rows = []
    for candidate_file in sorted(samples_dir.glob("authors/*/latest_article/article_candidate.json")):
        article_dir = candidate_file.parent
        html_files = sorted(article_dir.glob("*.html"))
        if not html_files:
            continue
        html = html_files[0].read_text(encoding="utf-8")
        soup = BeautifulSoup(html, "lxml")

        nd = parse_next_data(html)
        from_nd = extract_from_next_data(nd) if nd else {}
        from_meta = extract_from_meta(soup)
        from_dom = extract_from_dom(soup)

        is_post = bool(from_nd.get("_is_post_page") or from_meta.get("_is_post_page"))
        rows.append({
            "sample": article_dir.parent.name,
            "is_post_page": is_post,
            "available": from_nd.get("_available") is not False,
            "next_data": {f: bool(from_nd.get(f)) for f in FIELDS},
            "meta": {f: bool(from_meta.get(f)) for f in FIELDS},
            "dom": {f: bool(from_dom.get(f)) for f in FIELDS},
            "merged": {f: bool(from_nd.get(f) or from_meta.get(f) or from_dom.get(f)) for f in FIELDS},
        })
    return summarize(rows)


def summarize(rows: list[dict]) -> dict:
    posts = [r for r in rows if r["is_post_page"]]
    non_posts = [r for r in rows if not r["is_post_page"]]
    # body_html is legitimately absent on paywalled posts the account can't read
    accessible = [r for r in posts if r["available"]]

    def coverage(source: str, subset: list[dict]) -> dict:
        return {
            f: f"{sum(1 for r in subset if r[source][f])}/{len(subset)}"
            for f in FIELDS
        }

    report = {
        "total_samples": len(rows),
        "article_pages": len(posts),
        "accessible_articles": len(accessible),
        "paywalled_no_access": [r["sample"] for r in posts if not r["available"]],
        "non_article_pages": [r["sample"] for r in non_posts],
        "coverage_all_articles": {src: coverage(src, posts) for src in ["next_data", "meta", "dom", "merged"]},
        "coverage_accessible": {"merged": coverage("merged", accessible)},
        "gaps": [
            {"sample": r["sample"], "missing": [f for f in FIELDS if not r["merged"][f]]}
            for r in accessible
            if not all(r["merged"][f] for f in FIELDS)
        ],
    }
    return report


def build_rules(report: dict) -> dict:
    return {
        "version": 1,
        "audited_at": datetime.now(timezone.utc).isoformat(),
        "audit": {
            "article_pages": report["article_pages"],
            "accessible_articles": report["accessible_articles"],
            "total_samples": report["total_samples"],
            "coverage_merged_accessible": report["coverage_accessible"]["merged"],
        },
        "page_classification": {
            "is_article": [
                {"source": "next_data", "path": "props.pageProps.post.id", "check": "non_empty"},
                {"source": "meta", "selector": 'meta[property="og:type"]', "attr": "content", "equals": "article"},
            ],
            "is_available": {"source": "next_data", "path": "props.pageProps.available"},
        },
        "next_data": {
            "container": {"selector": 'script#__NEXT_DATA__[type="application/json"]', "format": "json"},
            "fields": {
                "post_id": "props.pageProps.post.id",
                "title": "props.pageProps.post.title",
                "published_at": "props.pageProps.post.date",
                "content_type": "props.pageProps.post.content_type",
                "author_name": "props.pageProps.project.project_title",
                "author_url": "props.pageProps.project.project_url",
                "body_html_raw_json": "props.pageProps.post.text",
                "body_html_chunks": "props.pageProps.formatedBreakPost",
                "images": "props.pageProps.imagesSrcs",
                "cover_image": "props.pageProps.post.image",
                "video_content_html": "props.pageProps.formatedVideoContent",
            },
            "notes": "post.text is {post_id, text, titleSearch, textSearch, ts} (dict or JSON string) and holds the COMPLETE body html incl. video embeds — primary. formatedBreakPost (rendered chunks split at the paywall break) drops video embeds — fallback only.",
        },
        "meta_fallback": {
            "title": {"selector": 'meta[property="og:title"]', "attr": "content", "transform": "split ' | ' take first"},
            "published_at": {"selector": 'meta[property="article:published_time"]', "attr": "content"},
            "cover_image": {"selector": 'meta[property="og:image"]', "attr": "content"},
            "json_ld": {"selector": 'script[type="application/ld+json"]', "type": "BlogPosting",
                        "fields": {"title": "headline", "published_at": "datePublished",
                                   "author_name": "author.name", "author_url": "author.url"}},
        },
        "dom_fallback": {
            "comment": "CSS-module hashes change on redeploy; match by prefix with [class*=...]",
            "title": '[class*="postFull_title"]',
            "published_at": '[class*="PostSecondHeader_date"]',
            "body_html": '[class*="postFull_postText"]',
            "images": '[class*="postFull_postText"] img[src]',
        },
        "url_patterns": {
            "article": "^https://sponsr\\.ru/[a-z0-9_-]+/\\d+(/[^/]*)?/?$",
            "author": "^https://sponsr\\.ru/[a-z0-9_-]+/?$",
        },
    }


def main() -> None:
    parser = argparse.ArgumentParser(description="Audit extraction selectors over captured samples")
    parser.add_argument("samples_dir", nargs="?", default=None)
    parser.add_argument("--write-rules", action="store_true", help="Write python/parser_rules.json")
    args = parser.parse_args()

    samples_dir = Path(args.samples_dir) if args.samples_dir else latest_samples_dir()
    if samples_dir is None or not samples_dir.is_dir():
        print("Samples dir not found", file=sys.stderr)
        raise SystemExit(1)

    report = audit(samples_dir)
    print(json.dumps(report, ensure_ascii=False, indent=2))

    if args.write_rules:
        rules_path = Path("python/parser_rules.json")
        rules_path.write_text(
            json.dumps(build_rules(report), ensure_ascii=False, indent=2), encoding="utf-8"
        )
        print(f"\nRules written to {rules_path}", file=sys.stderr)


if __name__ == "__main__":
    main()
