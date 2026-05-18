package com.sponsr.reader.ui.login

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    onBackClick: () -> Unit,
    onLoginSuccess: () -> Unit
) {
    var loading by remember { mutableStateOf(true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Login to Sponsr") },
                navigationIcon = { TextButton(onClick = onBackClick) { Text("‹") } }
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
                "Log in manually in the browser below (captcha works in WebView).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )

            android.webkit.WebView(androidx.compose.ui.platform.LocalContext.current).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.savePassword = false
                CookieManager.getInstance().setAcceptCookie(true)
            }.let { wv ->
                var webView by remember { mutableStateOf(wv) }
                LaunchedEffect(Unit) {
                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            loading = false
                            if (url != null && (url.contains("/dashboard") || url == "https://sponsr.ru/")) {
                                CookieManager.getInstance().flush()
                                onLoginSuccess()
                            }
                        }
                    }
                    webView.loadUrl("https://sponsr.ru/auth/signin/")
                }
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { webView },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
