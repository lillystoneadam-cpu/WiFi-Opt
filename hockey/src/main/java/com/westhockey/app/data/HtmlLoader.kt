package com.westhockey.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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

    /** Returns the page after its scripts ran, or null if it did not load in time. */
    suspend fun render(url: String, settleMs: Long = 3_000, timeoutMs: Long = 30_000): String? =
        withContext(Dispatchers.Main) {
            withTimeoutOrNull(timeoutMs) { renderInWebView(url, settleMs) }
        }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun renderInWebView(url: String, settleMs: Long): String? =
        suspendCancellableCoroutine { cont ->
            val web = WebView(context.applicationContext)
            val handler = Handler(Looper.getMainLooper())
            var done = false
            fun finish(html: String?) {
                if (done) return
                done = true
                handler.removeCallbacksAndMessages(null)
                web.stopLoading()
                web.destroy()
                if (cont.isActive) cont.resume(html)
            }
            web.settings.javaScriptEnabled = true
            web.settings.domStorageEnabled = true
            web.settings.userAgentString = USER_AGENT
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, loadedUrl: String) {
                    handler.removeCallbacksAndMessages(null)
                    handler.postDelayed({
                        view.evaluateJavascript("document.documentElement.outerHTML") { json ->
                            val html = runCatching { JSONTokener(json).nextValue() as? String }.getOrNull()
                            finish(html)
                        }
                    }, settleMs)
                }
            }
            cont.invokeOnCancellation { handler.post { finish(null) } }
            web.loadUrl(url)
        }

    companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
    }
}
