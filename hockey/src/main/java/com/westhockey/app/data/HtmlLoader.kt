package com.westhockey.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import org.json.JSONTokener
import org.jsoup.Jsoup
import java.util.Collections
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

    /** What the invisible browser ended up with, and the data requests the page made. */
    class RenderResult(val html: String?, val status: String, val requests: List<String>)

    /**
     * Loads [url] in an invisible WebView and returns the page once [ready] says its data is
     * there (checked every 1.5 s), or the last page seen when [timeoutMs] runs out.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun render(url: String, timeoutMs: Long = 40_000, ready: (String) -> Boolean): RenderResult =
        withContext(Dispatchers.Main) {
            val web = WebView(context.applicationContext)
            val requests = Collections.synchronizedList(mutableListOf<String>())
            val start = System.currentTimeMillis()
            var last: String? = null
            try {
                CookieManager.getInstance().setAcceptCookie(true)
                web.settings.javaScriptEnabled = true
                web.settings.domStorageEnabled = true
                web.settings.userAgentString = USER_AGENT
                web.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                        val u = request.url.toString()
                        // Note data requests (not images, fonts, styles, trackers) for problem reports.
                        if (!Regex("\\.(png|jpe?g|gif|svg|webp|woff2?|ttf|css)(\\?|$)|google|facebook|doubleclick|hotjar|cookie", RegexOption.IGNORE_CASE).containsMatchIn(u)) {
                            if (requests.size < 100) requests += "${request.method} $u"
                        }
                        return null
                    }
                }
                web.loadUrl(url)
                delay(2_000)
                while (System.currentTimeMillis() - start < timeoutMs) {
                    val html = outerHtml(web)
                    if (!html.isNullOrBlank()) {
                        last = html
                        if (withContext(Dispatchers.Default) { ready(html) }) {
                            return@withContext RenderResult(html, "data found after ${(System.currentTimeMillis() - start) / 1000} s", requests.toList())
                        }
                    }
                    delay(1_500)
                }
                RenderResult(last, "no data after ${timeoutMs / 1000} s", requests.toList())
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
