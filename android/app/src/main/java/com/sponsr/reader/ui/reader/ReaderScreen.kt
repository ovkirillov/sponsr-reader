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
    var showMenu by remember { mutableStateOf(false) }
    var hintText by remember { mutableStateOf("") }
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

    // Always shows (used for explicit action confirmation, e.g. bookmarking)
    fun showToast(text: String) {
        hintText = text
        scope.launch { delay(600); hintText = "" }
    }

    // Page-navigation hints — suppressed when the user disables navigation hints
    fun showHint(text: String) {
        if (showHints) showToast(text)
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

    fun turnPage(delta: Int, hint: String) {
        webView?.evaluateJavascript("pages()") { value ->
            val total = value?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            totalPages = total
            if (currentPage > total - 1) currentPage = total - 1
            val target = currentPage + delta
            when {
                target < 0 -> showHint(s.hintFirstPage)
                target > total - 1 -> showHint(s.hintLastPage)
                else -> {
                    userTurned = true
                    currentPage = target
                    goToPage(target)
                    showHint(hint)
                    onProgressChange(target.toFloat() / total, target, total)
                }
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
            TopAppBar(
                title = { Text(s.reader, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { com.sponsr.reader.ui.BackButton(onBackClick) },
                actions = {
                    // Selection indicator lives in the bar (between title and the mark-unread
                    // icon) so it never covers the text being selected.
                    if (selectionMode) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    s.selectMode,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(start = 10.dp)
                                )
                                IconButton(onClick = { exitSelection(); showMenu = false }) { Text("✕") }
                            }
                        }
                    }
                    // Close and mark this article unread (struck-through eye)
                    IconButton(onClick = onCloseUnread) {
                        StruckEye(MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        "${currentPage + 1}/$totalPages",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 16.dp)
                    )
                }
            )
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
                        loadDataWithBaseURL(baseUrl, wrapHtml(articleTitle, articleAuthor, publishedDate, articleHtml, initialFontPct, initialDark), "text/html", "UTF-8", null)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            if (!selectionMode) {
                // Single gesture layer: tap on a content link opens it externally; long-press
                // enters selection mode (native text handles for quoting); otherwise the
                // vertical zone decides prev / next / menu.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(showHints) {
                            val botPx = 86.dp.toPx()
                            detectTapGestures(
                                onPress = { off ->
                                    if (showHints) {
                                        pressZone = when {
                                            off.y < size.height * 0.28f -> 1
                                            off.y > size.height - botPx -> 3
                                            else -> 2
                                        }
                                        tryAwaitRelease()
                                        pressZone = 0
                                    }
                                },
                                onLongPress = { off ->
                                    // Enter quote-selection: select the word under the finger,
                                    // then hand touches to the WebView so handles are draggable.
                                    selectionMode = true
                                    webView?.evaluateJavascript("selectWordAt(${off.x / density},${off.y / density})", null)
                                },
                                onTap = { off ->
                                    val cx = off.x / density
                                    val cy = off.y / density
                                    val yTop = off.y < size.height * 0.28f
                                    val yBot = off.y > size.height - botPx
                                    webView?.evaluateJavascript("hrefAt($cx,$cy)") { raw ->
                                        val href = raw?.trim('"')?.takeIf { it.isNotBlank() && it != "null" }
                                        if (href != null) openExternal(href)
                                        else when {
                                            yTop -> turnPage(-1, s.hintPrevPage)
                                            yBot -> showMenu = !showMenu
                                            else -> turnPage(1, s.hintNextPage)
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    if (showHints && pressZone == 1)
                        Box(Modifier.fillMaxWidth().fillMaxHeight(0.28f).align(Alignment.TopCenter)) { ZoneTint(Color(0x407257D8)) }
                    if (showHints && pressZone == 2)
                        Box(Modifier.fillMaxWidth().fillMaxHeight(0.42f).align(Alignment.Center)) { ZoneTint(Color(0x407257D8)) }
                    if (showHints && pressZone == 3)
                        Box(Modifier.fillMaxWidth().height(86.dp).align(Alignment.BottomCenter)) { ZoneTint(Color(0x40277A54)) }
                }
            } else {
                // Selection mode: WebView owns the middle for drag-handles; only the bottom
                // band stays tappable to open the menu (→ "Цитата"). The selection indicator
                // is in the top bar so it never covers the text being selected.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(86.dp)
                        .align(Alignment.BottomCenter)
                        .pointerInput(Unit) { detectTapGestures { showMenu = !showMenu } }
                )
            }

            AnimatedVisibility(
                visible = hintText.isNotEmpty(),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    color = Color(0xCC242119),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(hintText, color = Color.White, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp), fontSize = 16.sp)
                }
            }

            if (showMenu) {
                Surface(
                    modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(bottom = 86.dp),
                    color = MaterialTheme.colorScheme.surface,
                    // flat + hairline top border instead of a tonal-elevation gradient (e-ink)
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        // Quote: save the current text selection as a highlight
                        TextButton(onClick = {
                            webView?.evaluateJavascript("selText()") { raw ->
                                val text = raw?.trim('"')?.replace("\\n", " ")?.replace("\\\"", "\"")?.trim()
                                if (!text.isNullOrBlank()) {
                                    onAddQuote(fractionNow(), text)
                                    showToast(s.quoteSaved)
                                } else showToast(s.selectFirst)
                                exitSelection()
                                showMenu = false
                            }
                        }) { Text(s.quote) }
                        TextButton(onClick = {
                            onAddBookmark(currentPage, fractionNow())
                            showMenu = false
                            showToast(s.bookmarkedPage(currentPage + 1))
                        }) { Text(s.mark) }
                        TextButton(onClick = { applyFont(fontPct + 10) }) { Text("А+") }
                        TextButton(onClick = { applyFont(fontPct - 10) }) { Text("А−") }
                        TextButton(onClick = { applyDark(!dark) }) { Text("💡", fontSize = 18.sp) }
                    }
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

private fun wrapHtml(rawTitle: String, rawAuthor: String, rawDate: String?, body: String, fontPct: Int, dark: Boolean): String {
    val title = escapeHtml(rawTitle)
    val author = escapeHtml(rawAuthor)
    val date = displayDate(rawDate)
    val meta = buildString {
        append(author)
        if (date.isNotEmpty()) append("<br><span id=\"date\">$date</span>")
    }
    val basePx = 17.0 * fontPct / 100.0     // A+/A- scale the 17px base
    val bg = if (dark) "#111111" else "#FFFDF7"
    val fg = if (dark) "#E6E4DE" else "#242119"
    val metaFg = if (dark) "#9a968d" else "#6d675c"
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
  function selText() { return window.getSelection().toString(); }
  function clearSel() { var s = window.getSelection(); if (s) s.removeAllRanges(); }
</script>
</head><body>
<div id="content">
  <div id="title">$title</div>
  <div id="meta">$meta</div>
  $body
</div>
</body></html>
""".trimIndent()
}
