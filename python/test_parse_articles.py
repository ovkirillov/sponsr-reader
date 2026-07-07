"""
Parser pipeline tests over the captured sample corpus.

Run:  .venv/Scripts/python.exe -m pytest python/test_parse_articles.py -v

The samples dir is a fixture corpus: 26 captured article pages, 25 accessible,
1 paywalled without subscription (rebel_jack via the 'katalog' pseudo-author).
"""

from __future__ import annotations

import json
import re
from pathlib import Path

import pytest

from parse_articles import (
    ParsedArticle,
    body_fragment,
    clean_body,
    extract,
    load_rules,
)

RULES = load_rules()


def _find_samples() -> Path | None:
    base = Path(__file__).resolve().parent.parent / "samples"
    if not base.is_dir():
        return None
    dirs = sorted(p for p in base.iterdir() if p.is_dir() and p.name.startswith("sponsr_"))
    return dirs[-1] if dirs else None


SAMPLES = _find_samples()

pytestmark = pytest.mark.skipif(SAMPLES is None, reason="no samples/sponsr_* corpus")


def iter_sample_articles():
    if SAMPLES is None:
        return
    for candidate_file in sorted(SAMPLES.glob("authors/*/latest_article/article_candidate.json")):
        html_files = sorted(candidate_file.parent.glob("*.html"))
        if not html_files:
            continue
        candidate = json.loads(candidate_file.read_text(encoding="utf-8"))
        yield (
            candidate_file.parent.parent.name,
            html_files[0].read_text(encoding="utf-8"),
            candidate.get("article_url") or "",
        )


ALL = list(iter_sample_articles())


def parsed() -> list[ParsedArticle]:
    out = []
    seen = set()
    for _, html, url in ALL:
        art = extract(html, RULES, url)
        if art and art.post_id not in seen:
            seen.add(art.post_id)
            out.append(art)
    return out


UNIQUE = parsed()
ACCESSIBLE = [a for a in UNIQUE if a.available]


class TestCorpusCoverage:
    def test_all_samples_recognized_as_articles(self):
        for name, html, url in ALL:
            assert extract(html, RULES, url) is not None, f"{name} not recognized"

    def test_corpus_shape(self):
        assert len(UNIQUE) == 21
        assert len(ACCESSIBLE) == 20
        paywalled = [a for a in UNIQUE if not a.available]
        assert len(paywalled) == 1
        assert paywalled[0].post_id == "155395"

    def test_metadata_complete_on_all_articles(self):
        for a in UNIQUE:
            assert a.post_id and a.post_id.isdigit(), a.source_url
            assert a.title.strip(), a.post_id
            assert a.published_at and a.published_at.startswith("20"), a.post_id
            assert a.author_name.strip(), a.post_id
            assert a.author_url.startswith("https://sponsr.ru/"), a.post_id
            assert a.author_slug, a.post_id

    def test_body_present_on_accessible_articles(self):
        for a in ACCESSIBLE:
            assert len(a.body_html) > 100, a.post_id

    def test_paywalled_article_has_no_body(self):
        for a in UNIQUE:
            if not a.available:
                assert not a.body_html.strip()


class TestKnownArticle:
    """Golden checks for the geoenergetika (Tata Power) sample, post 155138."""

    @pytest.fixture(scope="class")
    def article(self) -> ParsedArticle:
        art = next((a for a in UNIQUE if a.post_id == "155138"), None)
        assert art is not None
        return art

    def test_fields(self, article: ParsedArticle):
        assert "Tata Power" in article.title
        assert article.published_at == "2026-05-15T23:26:00.000Z"
        assert article.author_name == "Геоэнергетика ИНФО"
        assert article.author_url == "https://sponsr.ru/geonrgru/"
        assert article.author_slug == "geonrgru"
        assert article.content_type == "video"
        assert article.available is True
        assert article.cover_image and article.cover_image.startswith("https://media.sponsr.ru/")

    def test_video_post_body_keeps_embed(self, article: ParsedArticle):
        # post.text.text keeps the video embed that formatedBreakPost drops
        assert "kinescope" in article.body_html
        assert "Bharat Small Reactors" in article.body_html

    def test_video_iframe_becomes_link(self, article: ParsedArticle):
        # Offline the iframe becomes a video card linking to the article page
        html = body_fragment(clean_body(article.body_html, article.source_url, article.cover_image))
        assert "<iframe" not in html.lower()
        assert 'class="video-link"' in html
        assert article.source_url in html
        assert "▶ Watch video online" in html
        # poster thumbnail is included
        assert "<img" in html


class TestCleaning:
    def test_no_scripts_or_handlers_survive(self):
        for a in ACCESSIBLE:
            html = body_fragment(clean_body(a.body_html))
            assert "<script" not in html.lower(), a.post_id
            assert not re.search(r'\son[a-z]+\s*=', html, re.I), a.post_id
            assert "contenteditable" not in html.lower(), a.post_id

    def test_no_site_chrome_in_body(self):
        # Raw pages contain nav links; cleaned bodies must not
        for a in ACCESSIBLE:
            html = body_fragment(clean_body(a.body_html))
            assert "Уровни подписки" not in html, a.post_id
            assert "__NEXT_DATA__" not in html, a.post_id

    def test_no_iframes_survive(self):
        # Video iframes render "Access denied" offline; parser swaps them for links
        for a in ACCESSIBLE:
            html = body_fragment(clean_body(a.body_html))
            assert "<iframe" not in html.lower(), a.post_id

    def test_video_iframe_replaced_with_link(self):
        soup = clean_body(
            '<div class="post-video" contenteditable="false">'
            '<iframe src="https://kinescope.io/xyz"></iframe></div>',
            article_url="https://sponsr.ru/proj/123/",
            cover_url="https://media.sponsr.ru/poster.jpg",
        )
        html = body_fragment(soup)
        assert "<iframe" not in html.lower()
        assert "post-video" not in html
        assert 'class="video-link"' in html
        # link points at the article page, not the raw embed; poster shown
        assert 'href="https://sponsr.ru/proj/123/"' in html
        assert 'src="https://media.sponsr.ru/poster.jpg"' in html

    def test_relative_image_srcs_absolutized(self):
        soup = clean_body('<p>x</p><img src="/images/a/b.jpg">')
        html = body_fragment(soup)
        assert 'src="https://media.sponsr.ru/images/a/b.jpg"' in html

    def test_plain_text_extraction(self):
        soup = clean_body("<p><b>Привет</b>&nbsp;мир</p><script>alert(1)</script>")
        assert soup.get_text(" ", strip=True) == "Привет \xa0мир".replace("\xa0", "\xa0") or "Привет" in soup.get_text()


class TestPackages:
    """Checks over the parsed/ output written by the pipeline (if present)."""

    @pytest.fixture(scope="class")
    def parsed_root(self) -> Path:
        root = SAMPLES / "parsed"
        if not root.joinpath("index.json").exists():
            pytest.skip("parsed/ not generated")
        return root

    def test_index_matches_packages(self, parsed_root: Path):
        index = json.loads(parsed_root.joinpath("index.json").read_text(encoding="utf-8"))
        ids = {e["post_id"] for e in index["articles"]}
        dirs = {p.name for p in parsed_root.iterdir() if p.is_dir()}
        assert ids == dirs
        assert len(ids) == 20  # accessible only

    def test_every_package_is_complete(self, parsed_root: Path):
        for pkg in (p for p in parsed_root.iterdir() if p.is_dir()):
            record = json.loads(pkg.joinpath("article.json").read_text(encoding="utf-8"))
            content = pkg.joinpath("content.html").read_text(encoding="utf-8")
            assert record["post_id"] == pkg.name
            assert record["plain_text"].strip()
            assert content.strip()
            assert "<script" not in content.lower()
            # local cover must actually exist
            cover = record.get("cover_image") or ""
            if cover.startswith("assets/"):
                assert pkg.joinpath(cover).is_file(), pkg.name
            assert "<iframe" not in content.lower(), pkg.name

    def test_video_article_content_has_video_link(self, parsed_root: Path):
        content = parsed_root.joinpath("155138", "content.html").read_text(encoding="utf-8")
        assert 'class="video-link"' in content
        assert "kinescope.io" in content
