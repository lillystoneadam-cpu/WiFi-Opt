package com.westhockey.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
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

    /** Result of calling the England Hockey data service, with every attempt for problem reports. */
    class ApiResult(val body: String?, val attempts: List<String>)

    /** How the key is sent once a way that works has been found (null = not found yet). */
    @Volatile private var keyStyle: String? = null

    /**
     * GETs a data-service URL. The page gives a key but not how it is sent, so the common ways
     * are tried in turn (no key, then key in a header or query) until one answers with data.
     */
    suspend fun fetchApi(url: String, key: String?): ApiResult = withContext(Dispatchers.IO) {
        val styles = listOfNotNull(keyStyle) + listOf(
            "header:x-api-key", "none", "header:Ocp-Apim-Subscription-Key", "header:x-functions-key",
            "header:ApiKey", "header:Authorization", "query:key", "query:apiKey", "query:code", "query:api_key",
        )
        val attempts = mutableListOf<String>()
        for (style in styles.distinct()) {
            if (style != "none" && key == null) continue
            var target = url
            if (style.startsWith("query:")) {
                target = url + (if ('?' in url) "&" else "?") + style.removePrefix("query:") + "=" + key
            }
            val c = Jsoup.connect(target)
                .userAgent(USER_AGENT)
                .header("Accept", "application/json, text/plain, */*")
                .header("Origin", "https://west.englandhockey.co.uk")
                .header("Referer", "https://west.englandhockey.co.uk/")
                .ignoreContentType(true)
                .ignoreHttpErrors(true)
                .timeout(20_000)
                .maxBodySize(0)
            if (style.startsWith("header:")) {
                val h = style.removePrefix("header:")
                c.header(h, if (h == "Authorization") "Bearer $key" else key!!)
            }
            try {
                val res = c.execute()
                val body = res.body()
                val ok = res.statusCode() in 200..299 && body.trimStart().let { it.startsWith("{") || it.startsWith("[") }
                attempts += "$style -> HTTP ${res.statusCode()} ${body.take(120).replace(Regex("\\s+"), " ")}"
                if (ok) {
                    keyStyle = style
                    return@withContext ApiResult(body, attempts)
                }
            } catch (e: Exception) {
                attempts += "$style -> ${e.javaClass.simpleName}: ${e.message}"
            }
        }
        ApiResult(null, attempts)
    }

    /** What the invisible browser ended up with, and the data requests the page made. */
    class RenderResult(val html: String?, val status: String, val requests: List<String>, val console: List<String> = emptyList())

    /**
     * Loads [url] in an invisible WebView and returns the page once [ready] says its data is
     * there (checked every 1.5 s), or the last page seen when [timeoutMs] runs out.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun render(url: String, timeoutMs: Long = 40_000, ready: (String) -> Boolean): RenderResult =
        withContext(Dispatchers.Main) {
            val web = WebView(context.applicationContext)
            val requests = Collections.synchronizedList(mutableListOf<String>())
            val console = Collections.synchronizedList(mutableListOf<String>())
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
                            if (requests.size < 100) {
                                val hdrs = if ("/api/" in u) " " + request.requestHeaders.entries.joinToString(", ") { "${it.key}=${it.value.take(60)}" } else ""
                                requests += "${request.method} $u$hdrs"
                            }
                        }
                        return null
                    }
                }
                web.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        if (console.size < 30) console += "${m.messageLevel()}: ${m.message().take(200)} (${m.sourceId().substringAfterLast('/').take(40)}:${m.lineNumber()})"
                        return true
                    }
                }
                // A WebView that is never shown has no size, so pages that load lists as they
                // scroll into view never start. Give it a phone-sized page and scroll through it.
                val w = 1080; val h = 2400
                web.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                web.layout(0, 0, w, h)
                web.loadUrl(url)
                delay(2_000)
                while (System.currentTimeMillis() - start < timeoutMs) {
                    web.evaluateJavascript(
                        "(function(){var y=(window.__wh=(window.__wh||0)+800);window.scrollTo(0,y%Math.max(1,document.body.scrollHeight));" +
                            "window.dispatchEvent(new Event('scroll'));})()", null,
                    )
                    val html = outerHtml(web)
                    if (!html.isNullOrBlank()) {
                        last = html
                        if (withContext(Dispatchers.Default) { ready(html) }) {
                            return@withContext RenderResult(html, "data found after ${(System.currentTimeMillis() - start) / 1000} s", requests.toList(), console.toList())
                        }
                    }
                    delay(1_500)
                }
                RenderResult(last, "no data after ${timeoutMs / 1000} s", requests.toList(), console.toList())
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
