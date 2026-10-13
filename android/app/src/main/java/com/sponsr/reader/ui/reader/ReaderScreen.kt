package com.sponsr.reader.ui.reader

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Page-based reader (design: no scrolling — discrete pages).
 *
 * Pagination = CSS multi-columns laid out horizontally inside a non-scrollable
 * WebView: column stride is exactly 100vw (portrait: one column per page,
 * landscape: two), so page N starts at scrollLeft = N * innerWidth. Tap zones
 * drive window.scrollTo via evaluateJavascript; the WebView never receives
 * touch gestures because the zones overlay it.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    articleTitle: String,
    articleAuthor: String,
    articleHtml: String,
    publishedDate: String? = null,
    packageDir: String? = null,
    initialFraction: Float = 0f,
    showHints: Boolean = true,
    initialFontPct: Int = 100,
    initialDark: Boolean = false,
    onBackClick: () -> Unit,
    onCloseUnread: () -> Unit,
    onProgressChange: (fraction: Float, currentPage: Int, totalPages: Int) -> Unit,
    onAddBookmark: (page: Int, fraction: Float) -> Unit,
    onAddQuote: (fraction: Float, text: String) -> Unit = { _, _ -> },
    onFontChange: (Int) -> Unit = {},
    onThemeChange: (Boolean) -> Unit = {}
) {
    val s = com.sponsr.reader.ui.LocalStrings.current
    var currentPage by remember { mutableStateOf(0) }
    var totalPages by remember { mutableStateOf(1) }
    fun fractionNow() = if (totalPages > 0) currentPage.toFloat() / totalPages else 0f
    // Guards the saved page: don't persist (or let reflow re-restore) until the user turns a page.
    var userTurned by remember { mutableStateOf(false) }
    var fontPct by remember { mutableStateOf(initialFontPct) }
    var dark by remember { mutableStateOf(initialDark) }
    var selectionMode by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    val baseUrl = packageDir?.let { "file://$it/" } ?: "https://sponsr.ru"
    val context = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    var pressZone by remember { mutableStateOf(0) } // 0 none, 1 prev, 2 next, 3 menu

    fun openExternal(url: String) {
        try {
            context.startActivity(
                android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) { /* no browser / bad url */ }
    }

    fun goToPage(page: Int) {
        webView?.evaluateJavascript("goTo($page)", null)
    }

    // "page,total" from a JS call → update the counter state
    fun applyPageTotal(value: String?) {
        val parts = value?.trim('"')?.split(",")
        val total = parts?.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val page = parts?.getOrNull(0)?.toIntOrNull()?.coerceIn(0, total - 1) ?: 0
        totalPages = total
        currentPage = page
    }

    fun applyFont(p: Int) {
        val np = p.coerceIn(70, 200)
        fontPct = np
        // setFontKeep re-flows to the SAME text position (fraction), not the same page number
        webView?.evaluateJavascript("setFontKeep($np)") { applyPageTotal(it) }
        onFontChange(np)
    }

    fun applyDark(d: Boolean) {
        dark = d
        webView?.setBackgroundColor(AndroidColor.parseColor(if (d) "#111111" else "#FFFDF7"))
        webView?.evaluateJavascript("setDark($d)", null)
        onThemeChange(d)
    }

    fun exitSelection() {
        selectionMode = false
        webView?.evaluateJavascript("clearSel()", null)
    }

    /** Restore the saved text position (fraction) WITHOUT saving — never clobber progress on open. */
    fun applyRestore() {
        webView?.evaluateJavascript("restoreFrac($initialFraction)") { applyPageTotal(it) }
    }

    fun turnPage(delta: Int) {
        webView?.evaluateJavascript("pages()") { value ->
            val total = value?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            totalPages = total
            if (currentPage > total - 1) currentPage = total - 1
            val target = currentPage + delta
            if (target in 0..(total - 1)) {
                userTurned = true
                currentPage = target
                goToPage(target)
                onProgressChange(target.toFloat() / total, target, total)
            } else if (delta > 0) {
                // "Next" tapped on the last page: nowhere to turn, so the tap is the reader
                // saying they finished. Records 100% — and it is the only way a single-page
                // article (which can never be turned at all) is ever marked read.
                userTurned = true
                onProgressChange(currentPage.toFloat() / total, currentPage, total)
            }
        }
    }

    // Re-align after rotation: columns reflow to a new stride, page count changes,
    // and the old scrollLeft lands mid-column. Holder gives the factory-scoped
    // layout listener access to the current composition state.
    val realign = remember { arrayOf({}) }
    SideEffect {
        realign[0] = {
            // After a turn, keep the same text position across a rotation reflow (columns
            // change count). Before any turn, re-apply the saved position (late image reflow).
            if (userTurned) webView?.evaluateJavascript("restoreFrac(${fractionNow()})") { applyPageTotal(it) }
            else applyRestore()
        }
    }

    Scaffold(
        topBar = {
            // Custom bar spanning the full width so controls spread across the wide e-ink
            // panel evenly (SpaceBetween) instead of clustering in the left-aligned title slot.
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.sponsr.reader.ui.BackButton(onBackClick)
                    // Цитата: 1st tap arms text selection (native handles), 2nd tap saves.
                    BarIcon(active = selectionMode, onClick = {
                        if (!selectionMode) {
                            selectionMode = true
                            webView?.evaluateJavascript("selectStart()", null)
                        } else {
                            webView?.evaluateJavascript("selText()") { raw ->
                                val t = raw?.trim('"')?.replace("\\n", " ")?.replace("\\\"", "\"")?.trim()
                                if (!t.isNullOrBlank()) onAddQuote(fractionNow(), t)
                                exitSelection()
                            }
                        }
                    }) {
                        Text("❝", fontSize = 20.sp,
                            color = if (selectionMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    BarIcon(onClick = { onAddBookmark(currentPage, fractionNow()) }) { Text("🔖", fontSize = 18.sp) }
                    BarIcon(onClick = { applyFont(fontPct + 10) }) { Text("А+", fontSize = 15.sp) }
                    BarIcon(onClick = { applyFont(fontPct - 10) }) { Text("А−", fontSize = 15.sp) }
                    BarIcon(onClick = { applyDark(!dark) }) { Text("💡", fontSize = 18.sp) }
                    BarIcon(onClick = onCloseUnread) { StruckEye(MaterialTheme.colorScheme.onSurface) }
                    Text(
                        "${currentPage + 1}/$totalPages",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        // Opaque page-colored background: a transparent WebView leaves a faint
                        // translucent compositing seam down the left edge on some GPUs/e-ink panels.
                        setBackgroundColor(AndroidColor.parseColor(if (initialDark) "#111111" else "#FFFDF7"))
                        // JS is required for column pagination; content is sanitized by the parser
                        settings.javaScriptEnabled = true
                        settings.builtInZoomControls = false
                        settings.displayZoomControls = false
                        settings.allowFileAccess = true
                        isHorizontalScrollBarEnabled = false
                        isVerticalScrollBarEnabled = false
                        addOnLayoutChangeListener { view, l, t, r, b, ol, ot, or2, ob ->
                            if (r - l != or2 - ol || b - t != ob - ot) {
                                view.postDelayed({ realign[0]() }, 150)
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                webView = view
                                // Restore the saved page. Columns may still reflow as remote
                                // images load, so re-apply a few times until the user navigates
                                // — and never save during restore (that clobbered progress with 0).
                                applyRestore()
                                for (d in longArrayOf(300L, 900L, 1800L)) {
                                    view?.postDelayed({ if (!userTurned) applyRestore() }, d)
                                }
                            }
                        }
                        loadDataWithBaseURL(baseUrl, wrapHtml(articleTitle, articleAuthor, publishedDate, articleHtml, initialFontPct, initialDark, s.needNetwork), "text/html", "UTF-8", null)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Two tap zones only: top 34% = previous page, bottom 66% = next page. No menu
            // zone (the menu lives in the top bar). In selection mode the WebView owns every
            // touch so the native selection handles are draggable.
            if (!selectionMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(showHints) {
                            detectTapGestures(
                                onPress = { off ->
                                    if (showHints) {
                                        pressZone = if (off.y < size.height * 0.34f) 1 else 2
                                        tryAwaitRelease()
                                        pressZone = 0
                                    }
                                },
                                onLongPress = { off ->
                                    // long-press also arms selection at the touched word
                                    selectionMode = true
                                    webView?.evaluateJavascript("selectWordAt(${off.x / density},${off.y / density})", null)
                                },
                                onTap = { off ->
                                    val cx = off.x / density
                                    val cy = off.y / density
                                    val yTop = off.y < size.height * 0.34f
                                    webView?.evaluateJavascript("hrefAt($cx,$cy)") { raw ->
                                        val href = raw?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
                                        if (href != null) openExternal(href)
                                        else if (yTop) turnPage(-1) else turnPage(1)
                                    }
                                }
                            )
                        }
                ) {
                    if (showHints && pressZone == 1)
                        Box(Modifier.fillMaxWidth().fillMaxHeight(0.34f).align(Alignment.TopCenter)) { ZoneTint(Color(0x407257D8)) }
                    if (showHints && pressZone == 2)
                        Box(Modifier.fillMaxWidth().fillMaxHeight(0.66f).align(Alignment.BottomCenter)) { ZoneTint(Color(0x407257D8)) }
                }
            }
        }
    }
}

/**
 * Column stride math: with side margin M=16 and column gap G=32,
 * portrait column-width = 100vw-2M ⇒ stride (colw+G) = 100vw;
 * landscape column-width = 50vw-G ⇒ two columns per viewport, page stride 100vw.
 * Page N therefore starts exactly at scrollLeft = N * innerWidth.
 */
/**
 * "Close & mark unread" icon: an eye with a diagonal strike, drawn as vectors so it
 * stays crisp on the e-ink panel (emoji would render inconsistently).
 */
@Composable
private fun StruckEye(color: Color) {
    androidx.compose.foundation.Canvas(modifier = Modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.08f)
        // almond eye outline
        drawOval(
            color = color,
            topLeft = androidx.compose.ui.geometry.Offset(0f, h * 0.28f),
            size = androidx.compose.ui.geometry.Size(w, h * 0.44f),
            style = stroke
        )
        // pupil
        drawCircle(color = color, radius = w * 0.12f, center = center)
        // diagonal strike
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.88f),
            end = androidx.compose.ui.geometry.Offset(w * 0.88f, h * 0.12f),
            strokeWidth = w * 0.09f
        )
    }
}

/** Reader top-bar control: a rounded, outlined square so each button reads as distinct on e-ink. */
@Composable
private fun BarIcon(onClick: () -> Unit, active: Boolean = false, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
        color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.size(44.dp)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

/** Rounded, inset tap-zone feedback tint (sharp rectangles look crude on e-ink). */
@Composable
private fun ZoneTint(color: Color) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(6.dp)
            .background(color, androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
    )
}

private fun escapeHtml(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

/** ISO or yyyy-MM-dd date prefix -> dd.MM.yyyy for display; blank stays blank. */
private fun displayDate(raw: String?): String {
    val d = raw?.take(10) ?: return ""
    val m = Regex("""(\d{4})-(\d{2})-(\d{2})""").find(d) ?: return ""
    val (y, mo, day) = m.destructured
    return "$day.$mo.$y"
}

private fun wrapHtml(rawTitle: String, rawAuthor: String, rawDate: String?, body: String, fontPct: Int, dark: Boolean, offlineLabel: String): String {
    val title = escapeHtml(rawTitle)
    val author = escapeHtml(rawAuthor)
    val date = displayDate(rawDate)
    val meta = buildString {
        append(author)
        if (date.isNotEmpty()) append("<br><span id=\"date\">$date</span>")
    }
    val offlineJs = offlineLabel.replace("\\", "").replace("\"", "")
    val basePx = 17.0 * fontPct / 100.0     // A+/A- scale the 17px base
    val bg = if (dark) "#111111" else "#FFFDF7"
    val fg = if (dark) "#E6E4DE" else "#242119"
    val metaFg = if (dark) "#9a968d" else "#6d675c"
    val phFg = if (dark) "#8d8880" else "#8a857b"
    val phBorder = if (dark) "#4a4740" else "#c7c2b7"
    return """
<!DOCTYPE html>
<html><head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<style>
  html, body { margin: 0; padding: 0; overflow: hidden; height: 100%; }
  body {
    font-family: sans-serif; font-size: ${"%.1f".format(basePx)}px; line-height: 1.42;
    color: $fg; background: $bg;
    box-sizing: border-box; padding: 8px 14px;
    -webkit-user-select: text;
  }
  /* tighter margin + full-height columns pack the most lines onto each page */
  #content {
    height: calc(100vh - 16px);
    overflow: hidden;
    column-gap: 28px;
    column-fill: auto;
    column-width: calc(100vw - 28px);
  }
  @media (orientation: landscape) {
    #content { column-width: calc(50vw - 28px); }
  }
  img { max-width: 100%; height: auto; break-inside: avoid; }
  /* stands in for an image that is not in the local package yet */
  .img-offline {
    display: flex; align-items: center; justify-content: center;
    width: 100%; min-height: 84px; margin: 0.5em 0; padding: 0.6em;
    box-sizing: border-box; break-inside: avoid;
    border: 1px dashed $phBorder; border-radius: 8px;
    color: $phFg; font-size: 0.82em; text-align: center;
  }
  h1, h2, h3 { line-height: 1.2; break-after: avoid; }
  p { margin: 0 0 0.6em; }
  blockquote { margin: 0.6em 0 0.6em 1em; padding-left: 0.8em; border-left: 3px solid #7257D8; }
  a { color: #7ea0ff; }
  #meta { color: $metaFg; font-size: 0.8em; margin-bottom: 0.7em; }
  #title { font-size: 1.3em; font-weight: 700; line-height: 1.2; margin-bottom: 0.3em; }
  .video-link { display: block; text-decoration: none; color: #7ea0ff; }
  .video-link img { display: block; width: 100%; border-radius: 8px; }
  .video-label { display: block; margin-top: 6px; font-weight: 600; }
</style>
<script>
  function el() { return document.getElementById('content'); }
  // ---- Russian hyphenation: P. Khristov's algorithm (Dymchenko/Varsanofyev mod.) ----
  // Soft hyphens mark allowed break points; the browser only breaks where a line is full.
  // Latin words never match the Cyrillic classes, so English text is left untouched (ragged).
  var SHY = String.fromCharCode(173); // U+00AD soft hyphen
  var RV = 'аеёиоуыэюяАЕЁИОУЫЭЮЯ';                        // vowels
  var RC = 'бвгджзклмнпрстфхцчшщБВГДЖЗКЛМНПРСТФХЦЧШЩ';   // consonants
  var RZ = 'йьъЙЬЪ';                                      // never begin a carried-over part
  var RA = RV + RC + RZ;
  var RULES = [
    new RegExp('([' + RZ + '])([' + RA + '][' + RA + '])', 'g'),                        // й/ь/ъ - хх
    new RegExp('([' + RV + '])([' + RV + '][' + RA + '])', 'g'),                        // г-гх
    new RegExp('([' + RV + '][' + RC + '])([' + RC + '][' + RV + '])', 'g'),            // гс-сг
    new RegExp('([' + RC + '][' + RV + '])([' + RC + '][' + RV + '])', 'g'),            // сг-сг
    new RegExp('([' + RV + '][' + RC + '])([' + RC + '][' + RC + '][' + RV + '])', 'g'),// гс-ссг
    new RegExp('([' + RV + '][' + RC + '][' + RC + '])([' + RC + '][' + RC + '][' + RV + '])', 'g') // гсс-ссг
  ];
  function hyphenWord(w) {
    if (w.length < 6 || /^[А-ЯЁ]+$/.test(w)) return w;   // short words and abbreviations stay whole
    for (var i = 0; i < RULES.length; i++) {
      w = w.replace(RULES[i], '$1' + SHY + '$2');
      w = w.replace(RULES[i], '$1' + SHY + '$2');        // 2nd pass: /g skips overlapping matches
    }
    return w;
  }
  function hyphenate() {
    var root = el();
    var walk = document.createTreeWalker(root, NodeFilter.SHOW_TEXT, null, false);
    var nodes = [], n;
    while ((n = walk.nextNode())) {
      var p = n.parentElement, skip = false;
      while (p && p !== root) {
        var t = p.tagName;
        if (t === 'PRE' || t === 'CODE' || t === 'SCRIPT' || t === 'STYLE' || p.id === 'title') { skip = true; break; }
        p = p.parentElement;
      }
      if (!skip && /[а-яёА-ЯЁ]{6,}/.test(n.nodeValue)) nodes.push(n);
    }
    for (var i = 0; i < nodes.length; i++)
      nodes[i].nodeValue = nodes[i].nodeValue.replace(/[а-яёА-ЯЁ]{6,}/g, hyphenWord);
    // Russian-dominant blocks get book-style justification; Latin blocks stay ragged-left
    // (explicit 'left' so they don't inherit justify from a justified container).
    var blocks = root.querySelectorAll('p, li, blockquote, div');
    for (var j = 0; j < blocks.length; j++) {
      var b = blocks[j];
      if (b.id === 'title' || b.id === 'meta') continue;
      var txt = b.textContent || '';
      var cyr = (txt.match(/[а-яё]/gi) || []).length;
      var lat = (txt.match(/[a-z]/gi) || []).length;
      if (cyr > lat) b.style.textAlign = 'justify';
      else if (lat > 0) b.style.textAlign = 'left';
    }
  }
  // ------------------------------------------------------------------------------
  function stride() { return window.innerWidth; }
  function pages() { return Math.max(1, Math.ceil(el().scrollWidth / stride() - 0.02)); }
  function goTo(p) { el().scrollLeft = Math.round(p * stride()); }
  function hrefAt(x, y) {
    var e = document.elementFromPoint(x, y);
    while (e) { if (e.tagName === 'A' && e.getAttribute('href')) return e.href; e = e.parentElement; }
    return '';
  }
  // snap to the page holding content fraction f (0..1); returns "page,total"
  function restoreFrac(f) {
    var total = pages();
    var t = Math.round(f * el().scrollWidth / stride());
    t = Math.max(0, Math.min(total - 1, t));
    el().scrollLeft = t * stride();
    return t + ',' + total;
  }
  // change font but keep the same text position, not the same page number; returns "page,total"
  function setFontKeep(p) {
    var sw = el().scrollWidth;
    var f = sw > 0 ? el().scrollLeft / sw : 0;
    document.body.style.fontSize = (17 * p / 100) + 'px';
    return restoreFrac(f);
  }
  function setDark(d) {
    document.body.style.background = d ? '#111111' : '#FFFDF7';
    document.body.style.color = d ? '#E6E4DE' : '#242119';
  }
  // select the word at a point so native selection handles appear for quoting
  function selectWordAt(x, y) {
    var r = document.caretRangeFromPoint(x, y); if (!r) return;
    var s = window.getSelection(); s.removeAllRanges(); s.addRange(r);
    try { s.modify('move','backward','word'); s.modify('extend','forward','word'); } catch(e) {}
  }
  // soft hyphens are layout-only: strip them from saved quotes
  function selText() { return window.getSelection().toString().replace(new RegExp(SHY, 'g'), ''); }
  function clearSel() { var s = window.getSelection(); if (s) s.removeAllRanges(); }
  // Images are referenced straight from media.sponsr.ru and are not packaged for offline
  // use, so without a connection they fail to load. Swap each failed one for a labelled
  // box instead of the browser's broken-image glyph. Runs before hyphenate()/pagination
  // so the page count already accounts for the placeholders.
  var OFFLINE_LABEL = 'Need network';
  function imgOffline(img) {
    if (!img || !img.parentNode || img.getAttribute('data-off') === '1') return;
    img.setAttribute('data-off', '1');
    var box = document.createElement('span');
    box.className = 'img-offline';
    box.textContent = OFFLINE_LABEL;
    img.parentNode.replaceChild(box, img);
  }
  function watchImages() {
    var imgs = document.getElementsByTagName('img');
    for (var i = imgs.length - 1; i >= 0; i--) {
      var im = imgs[i];
      im.onerror = function () { imgOffline(this); };
      // already finished and empty => it failed before this script ran
      if (im.complete && im.naturalWidth === 0) imgOffline(im);
    }
  }
  // arm a selection (handles appear) near the top of the visible column when the Quote button is pressed
  function selectStart() {
    var x = Math.round(window.innerWidth * 0.28);
    var r = document.caretRangeFromPoint(x, 70) || document.caretRangeFromPoint(x, Math.round(window.innerHeight * 0.3));
    if (!r) return;
    var s = window.getSelection(); s.removeAllRanges(); s.addRange(r);
    try { s.modify('move','backward','word'); s.modify('extend','forward','word'); } catch(e) {}
  }
</script>
</head><body>
<div id="content">
  <div id="title">$title</div>
  <div id="meta">$meta</div>
  $body
</div>
<script>
  OFFLINE_LABEL = "$offlineJs";
  watchImages();
  hyphenate();
</script>
</body></html>
""".trimIndent()
}
