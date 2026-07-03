package com.sponsr.reader.ui.reader

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    articleTitle: String,
    articleAuthor: String,
    articleHtml: String,
    packageDir: String? = null,
    currentPage: Int,
    totalPages: Int,
    onBackClick: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onMenuToggle: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var hintText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }
    // file:// base makes relative assets/ image srcs resolve inside the imported package
    val baseUrl = packageDir?.let { "file://$it/" } ?: "https://sponsr.ru"

    fun showHint(text: String) {
        hintText = text
        scope.launch { delay(600); hintText = "" }
    }

    LaunchedEffect(articleHtml, baseUrl) {
        webView?.loadDataWithBaseURL(
            baseUrl,
            wrapHtml(articleHtml),
            "text/html", "UTF-8", null
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reader", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { TextButton(onClick = onBackClick) { Text("‹") } },
                actions = { Text("Aa", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Text(articleTitle, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "$articleAuthor · page $currentPage/$totalPages",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                setBackgroundColor(AndroidColor.TRANSPARENT)
                                settings.javaScriptEnabled = false
                                settings.builtInZoomControls = false
                                settings.displayZoomControls = false
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                // package assets are file:// subresources (default is off since API 30)
                                settings.allowFileAccess = true
                                setInitialScale(100)
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        webView = view
                                    }
                                }
                                loadDataWithBaseURL(
                                    baseUrl,
                                    wrapHtml(articleHtml),
                                    "text/html", "UTF-8", null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Tap zone overlay — clickable boxes on top of WebView
            val topSource = remember { MutableInteractionSource() }
            val topPressed by topSource.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.28f)
                    .align(Alignment.TopCenter)
                    .clickable(interactionSource = topSource, indication = null) { onPrevPage(); showHint("Previous page") }
            ) { if (topPressed) Box(Modifier.fillMaxSize().background(Color(0x407257D8))) }

            val midSource = remember { MutableInteractionSource() }
            val midPressed by midSource.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.42f)
                    .align(Alignment.Center)
                    .clickable(interactionSource = midSource, indication = null) { onNextPage(); showHint("Next page") }
            ) { if (midPressed) Box(Modifier.fillMaxSize().background(Color(0x407257D8))) }

            val botSource = remember { MutableInteractionSource() }
            val botPressed by botSource.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .align(Alignment.BottomCenter)
                    .clickable(interactionSource = botSource, indication = null) { showMenu = !showMenu; onMenuToggle(); showHint("Actions") }
            ) { if (botPressed) Box(Modifier.fillMaxSize().background(Color(0x40277A54))) }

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
                    tonalElevation = 8.dp
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(onClick = { showMenu = false }) { Text("TOC") }
                        TextButton(onClick = { showMenu = false }) { Text("Mark") }
                        TextButton(onClick = { showMenu = false }) { Text("Text") }
                        TextButton(onClick = { showMenu = false }) { Text("Refresh") }
                    }
                }
            }
        }
    }
}

private fun wrapHtml(body: String): String = """
<!DOCTYPE html>
<html><head>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<style>
  body { font-family: sans-serif; font-size: 16px; line-height: 1.6; padding: 0 8px; color: #242119; background: #FFFDF7; }
  img { max-width: 100%; height: auto; }
  a { color: #7257D8; }
  h1, h2, h3 { line-height: 1.2; }
</style></head><body>$body</body></html>
""".trimIndent()
