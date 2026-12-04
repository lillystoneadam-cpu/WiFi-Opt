package com.westhockey.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import org.json.JSONTokener
import org.jsoup.Jsoup
import kotlin.coroutines.resume

/**
 * Downloads pages. [fetch] gets the HTML the server sends. Some England Hockey pages fill in
 * their tables with JavaScript, so [render] loads the page in an invisible WebView and reads
 * the finished page instead.
 */
class HtmlLoader(private val context: Context) {

    suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        Jsoup.connect(url)
            .userAgent(USER_AGENT)
            .header("Accept-Language", "en-GB,en;q=0.9")
            .timeout(20_000)
            .maxBodySize(0)
            .followRedirects(true)
            .ignoreHttpErrors(false)
            .execute()
            .body()
    }

    /**
     * Loads [url] in an invisible WebView and returns the page once [ready] says its data is
     * there (checked every 1.5 s), or the last page seen when [timeoutMs] runs out.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun render(url: String, timeoutMs: Long = 30_000, ready: (String) -> Boolean): String? =
        withContext(Dispatchers.Main) {
            val web = WebView(context.applicationContext)
            try {
                CookieManager.getInstance().setAcceptCookie(true)
                web.settings.javaScriptEnabled = true
                web.settings.domStorageEnabled = true
                web.settings.userAgentString = USER_AGENT
                web.webViewClient = WebViewClient()
                web.loadUrl(url)
                val start = System.currentTimeMillis()
                var last: String? = null
                delay(2_000)
                while (System.currentTimeMillis() - start < timeoutMs) {
                    val html = outerHtml(web)
                    if (!html.isNullOrBlank()) {
                        last = html
                        if (withContext(Dispatchers.Default) { ready(html) }) return@withContext html
                    }
                    delay(1_500)
                }
                last
            } finally {
                web.stopLoading()
                web.destroy()
            }
        }

    private suspend fun outerHtml(web: WebView): String? = suspendCancellableCoroutine { cont ->
        web.evaluateJavascript("document.documentElement.outerHTML") { json ->
            val html = runCatching { JSONTokener(json).nextValue() as? String }.getOrNull()
            if (cont.isActive) cont.resume(html)
        }
    }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    }
}
