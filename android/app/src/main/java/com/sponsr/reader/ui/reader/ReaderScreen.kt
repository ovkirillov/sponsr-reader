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
    initialPage: Int = 0,
    showHints: Boolean = true,
    onBackClick: () -> Unit,
    onCloseUnread: () -> Unit,
    onProgressChange: (currentPage: Int, totalPages: Int) -> Unit,
    onAddBookmark: (page: Int) -> Unit
) {
    val s = com.sponsr.reader.ui.LocalStrings.current
    var showMenu by remember { mutableStateOf(false) }
    var hintText by remember { mutableStateOf("") }
    var currentPage by remember { mutableStateOf(initialPage) }
    var totalPages by remember { mutableStateOf(1) }
    // Guards the saved page: don't persist (or let reflow re-restore) until the user turns a page.
    var userTurned by remember { mutableStateOf(false) }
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

    /** Restore the saved page WITHOUT saving — never clobber stored progress on open. */
    fun applyRestore() {
        webView?.evaluateJavascript("pages()") { value ->
            val total = value?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            totalPages = total
            val page = initialPage.coerceIn(0, total - 1)
            currentPage = page
            webView?.evaluateJavascript("goTo($page)", null)
        }
    }

    /** Re-read page count (images may load late and reflow columns), then run [then]. */
    fun refreshPages(then: (Int) -> Unit = {}) {
        webView?.evaluateJavascript("pages()") { value ->
            val total = value?.toIntOrNull()?.coerceAtLeast(1) ?: 1
            totalPages = total
            if (currentPage > total - 1) currentPage = total - 1
            then(total)
        }
    }

    fun turnPage(delta: Int, hint: String) {
        refreshPages { total ->
            val target = currentPage + delta
            when {
                target < 0 -> showHint(s.hintFirstPage)
                target > total - 1 -> showHint(s.hintLastPage)
                else -> {
                    userTurned = true
                    currentPage = target
                    goToPage(target)
                    showHint(hint)
                    onProgressChange(target, total)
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
            // After a turn, keep the reader on the current page across a rotation reflow.
            // Before any turn, re-apply the saved page (late image reflow changes page count).
            if (userTurned) refreshPages { goToPage(currentPage) } else applyRestore()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(s.reader, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { com.sponsr.reader.ui.BackButton(onBackClick) },
                actions = {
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
                        setBackgroundColor(AndroidColor.parseColor("#FFFDF7"))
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
                        loadDataWithBaseURL(baseUrl, wrapHtml(articleTitle, articleAuthor, publishedDate, articleHtml), "text/html", "UTF-8", null)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Tap zone overlay — consumes all touches, WebView itself never scrolls
            val topSource = remember { MutableInteractionSource() }
            // Single gesture layer: a tap on a content link opens it externally; otherwise the
            // vertical zone decides prev / next / menu. (Three clickable overlays used to swallow
            // every touch, so in-content links like "Watch video online" were never tappable.)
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
                        TextButton(onClick = { showMenu = false }) { Text(s.toc) }
                        TextButton(onClick = {
                            onAddBookmark(currentPage)
                            showMenu = false
                            showToast(s.bookmarkedPage(currentPage + 1))
                        }) { Text(s.mark) }
                        TextButton(onClick = { showMenu = false }) { Text(s.textBtn) }
                        TextButton(onClick = {
                            showMenu = false
                            webView?.loadDataWithBaseURL(baseUrl, wrapHtml(articleTitle, articleAuthor, publishedDate, articleHtml), "text/html", "UTF-8", null)
                        }) { Text(s.refresh) }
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

private fun wrapHtml(rawTitle: String, rawAuthor: String, rawDate: String?, body: String): String {
    val title = escapeHtml(rawTitle)
    val author = escapeHtml(rawAuthor)
    val date = displayDate(rawDate)
    // author on its own line, published date beneath it
    val meta = buildString {
        append(author)
        if (date.isNotEmpty()) append("<br><span id=\"date\">$date</span>")
    }
    return """
<!DOCTYPE html>
<html><head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<style>
  html, body { margin: 0; padding: 0; overflow: hidden; height: 100%; }
  body {
    font-family: sans-serif; font-size: 17px; line-height: 1.55;
    color: #242119; background: #FFFDF7;
    box-sizing: border-box; padding: 12px 16px;
  }
  #content {
    height: calc(100vh - 24px);
    overflow: hidden;   /* makes scrollWidth include overflow columns and enables programmatic scrollLeft */
    column-gap: 32px;
    column-fill: auto;
    column-width: calc(100vw - 32px);
  }
  @media (orientation: landscape) {
    #content { column-width: calc(50vw - 32px); }
  }
  img { max-width: 100%; height: auto; break-inside: avoid; }
  h1, h2, h3 { line-height: 1.25; break-after: avoid; }
  p { margin: 0 0 0.8em; }
  blockquote { margin: 0.8em 0 0.8em 1em; padding-left: 0.8em; border-left: 3px solid #7257D8; }
  a { color: #7257D8; }
  .post-video, iframe { max-width: 100%; break-inside: avoid; }
  #meta { color: #6d675c; font-size: 13px; margin-bottom: 0.9em; }
  #title { font-size: 22px; font-weight: 700; line-height: 1.25; margin-bottom: 0.35em; }
  .video-wrap { break-inside: avoid; }
  .video-link { display: block; text-decoration: none; color: #7257D8; }
  .video-link img { display: block; width: 100%; border-radius: 8px; }
  .video-label { display: block; margin-top: 6px; font-weight: 600; }
</style>
<script>
  function el() { return document.getElementById('content'); }
  function stride() { return window.innerWidth; }
  // -0.02 absorbs the trailing gap/margin so an exact fit doesn't round up a phantom page
  function pages() {
    return Math.max(1, Math.ceil(el().scrollWidth / stride() - 0.02));
  }
  function goTo(p) { el().scrollLeft = Math.round(p * stride()); }
  // href of an anchor at viewport point (x,y) in CSS px, walking up from the hit element
  function hrefAt(x, y) {
    var e = document.elementFromPoint(x, y);
    while (e) { if (e.tagName === 'A' && e.getAttribute('href')) return e.href; e = e.parentElement; }
    return '';
  }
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
