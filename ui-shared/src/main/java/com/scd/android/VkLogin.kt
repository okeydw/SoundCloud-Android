package com.scd.android

import com.scd.android.ui.R

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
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

object VkAuth {
    private const val CLIENT_ID = "2685278"
    const val AUTH_URL =
        "https://oauth.vk.com/authorize?client_id=$CLIENT_ID&scope=audio,offline&redirect_uri=https://oauth.vk.com/blank.html&display=mobile&response_type=token&v=5.131"
    private val RAW_TOKEN = Regex("^[A-Za-z0-9._-]{60,}$")

    fun forget() {
        runCatching {
            val cm = CookieManager.getInstance()
            val sites = listOf(
                "https://vk.com",
                "https://m.vk.com",
                "https://oauth.vk.com",
                "https://id.vk.com",
                "https://login.vk.com",
                "https://vk.ru",
            )
            sites.forEach { site ->
                cm.getCookie(site)?.split(';')?.map { it.substringBefore('=').trim() }?.filter { it.isNotEmpty() }?.forEach { name ->
                    cm.setCookie(site, "$name=; Max-Age=0; Path=/")
                    cm.setCookie(site, "$name=; Max-Age=0; Path=/; Domain=.vk.com")
                    cm.setCookie(site, "$name=; Max-Age=0; Path=/; Domain=.vk.ru")
                }
            }
            cm.flush()
        }
    }

    fun tokenFrom(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (text.contains("access_token=")) {
            val part = text.substringAfter('#', "").ifEmpty { text.substringAfter('?', "") }
            return part.split('&')
                .firstOrNull { it.startsWith("access_token=") }
                ?.substringAfter('=')
                ?.let { Uri.decode(it) }
                ?.takeIf { it.length >= 20 }
        }
        if (text.startsWith("vk1.a.") && text.length >= 40) return text
        if (!text.contains("://") && RAW_TOKEN.matches(text)) return text
        return null
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun VkLoginDialog(onDismiss: () -> Unit, onToken: (String) -> Unit) {
    val latest by rememberUpdatedState(onToken)
    var loading by remember { mutableStateOf(true) }
    var done by remember { mutableStateOf(false) }
    fun check(url: String?): Boolean {
        if (done) return true
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        if (host != "oauth.vk.com" && host != "oauth.vk.ru") return false
        val token = VkAuth.tokenFrom(url) ?: return false
        done = true
        Logs.add("import", "vk token received")
        latest(token)
        return true
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.import_vk_login_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.import_vk_login_hint),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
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
                            CookieManager.getInstance().setAcceptCookie(true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                    check(request.url?.toString())

                                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                    loading = true
                                    if (check(url)) view.stopLoading()
                                }

                                override fun onPageFinished(view: WebView, url: String?) {
                                    loading = false
                                    check(url)
                                }

                                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                                    check(url)
                                }
                            }
                            loadUrl(VkAuth.AUTH_URL)
                        }
                    },
                    onRelease = { it.stopLoading(); it.destroy() },
                )
            }
        }
    }
}
