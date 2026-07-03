package com.sponsr.reader.ui.login

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** True when the Sponsr session cookie is present (set only after a successful login). */
fun hasSponsrSession(): Boolean = try {
    CookieManager.getInstance().getCookie("https://sponsr.ru")?.contains("SESS=") == true
} catch (e: Exception) {
    false
}

/**
 * Manual login in an embedded WebView (Yandex SmartCaptcha solves naturally here).
 *
 * Closes itself when the SESS session cookie appears after navigation away from
 * /auth/ — detected via doUpdateVisitedHistory because Sponsr is a Next.js SPA and
 * client-side redirects never fire onPageFinished. The Done button is the manual
 * escape hatch for flows the auto-detect misses (B2).
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    onClose: () -> Unit
) {
    var loading by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val currentOnClose by rememberUpdatedState(onClose)
    var finished by remember { mutableStateOf(false) }

    fun finish() {
        if (!finished) {
            finished = true
            CookieManager.getInstance().flush()
            currentOnClose()
        }
    }

    val webView = remember {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    loading = false
                    maybeAutoClose(url)
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    maybeAutoClose(url)
                }

                private fun maybeAutoClose(url: String?) {
                    if (url != null && !url.contains("/auth/") && hasSponsrSession()) {
                        finish()
                    }
                }
            }
            loadUrl("https://sponsr.ru/auth/signin/")
        }
    }

    DisposableEffect(Unit) {
        onDispose { webView.destroy() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Login to Sponsr") },
                navigationIcon = { TextButton(onClick = { finish() }) { Text("‹") } },
                actions = { TextButton(onClick = { finish() }) { Text("Done") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                "Log in manually in the browser below, then tap Done if this screen doesn't close itself.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
