package com.scd.android

import com.scd.android.ui.R

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.concurrent.atomic.AtomicBoolean

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MobileAccessDialog(
    url: String,
    onDismiss: () -> Unit,
    onOpenBrowser: () -> Unit,
    onCallback: (MobileAuthCallback) -> Unit,
) {
    val latestCallback by rememberUpdatedState(onCallback)
    var loading by remember { mutableStateOf(true) }
    val done = remember { AtomicBoolean(false) }

    fun intercept(target: String?): Boolean {
        if (target.isNullOrBlank()) return false
        val cb = MobileAuthParser.parse(target)
        if (cb != null) {
            if (done.compareAndSet(false, true)) {
                Logs.add("auth", "mobile link callback captured")
                latestCallback(cb)
            }
            return true
        }
        return target.startsWith("sc://", ignoreCase = true)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.sc_extended), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.sc_link_webview_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(onClick = onOpenBrowser) { Text(stringResource(R.string.sc_open_browser)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.userAgentString = GoogleAuth.MOBILE_UA
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                    intercept(request.url?.toString())

                                override fun onPageStarted(view: WebView, pageUrl: String?, favicon: Bitmap?) {
                                    loading = true
                                    if (intercept(pageUrl)) view.stopLoading()
                                }

                                override fun onPageFinished(view: WebView, pageUrl: String?) {
                                    loading = false
                                    intercept(pageUrl)
                                }
                            }
                            loadUrl(url)
                        }
                    },
                    onRelease = {
                        it.stopLoading()
                        it.destroy()
                    },
                )
            }
        }
    }
}
