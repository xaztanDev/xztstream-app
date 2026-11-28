package com.example.data.remote

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

internal class ProviderStreamScriptExecutor(context: Context) {
    private val appContext = context.applicationContext

    suspend fun execute(
        script: String,
        origin: String,
        providerId: String,
        link: String,
        type: String,
        tmdbId: String?,
        imdbId: String?
    ): String = withTimeout(EXECUTION_TIMEOUT_MS) {
        withContext(Dispatchers.Main.immediate) {
            val webView = WebView(appContext)
            try {
                webView.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_NO_CACHE
                }
                CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)

                suspendCancellableCoroutine<Unit> { continuation ->
                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String?) {
                            if (continuation.isActive) continuation.resume(Unit)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest
                        ): Boolean = true
                    }
                    webView.loadDataWithBaseURL(
                        "$origin/",
                        "<!doctype html><html><head><meta charset=\"utf-8\"></head><body></body></html>",
                        "text/html",
                        "UTF-8",
                        null
                    )
                }

                val bootstrap = """
                    window.__xztStreamPayload = undefined;
                    try {
                        window.exports = {};
                        window.module = { exports: window.exports };
                        eval(${JSONObject.quote(script)});
                        var streamModule = window.module.exports || window.exports;
                        if (typeof streamModule.getStream !== "function") {
                            throw new Error("Provider module does not export getStream");
                        }
                        Promise.resolve(streamModule.getStream({
                            link: ${JSONObject.quote(link)},
                            type: ${JSONObject.quote(type)},
                            providerContext: {
                                providerId: ${JSONObject.quote(providerId)},
                                    baseUrl: ${JSONObject.quote(origin)},
                                    tmdbId: ${JSONObject.quote(tmdbId.orEmpty())},
                                    imdbId: ${JSONObject.quote(imdbId.orEmpty())}
                            }
                        })).then(function(streams) {
                            if (!Array.isArray(streams)) {
                                throw new Error("Provider response is not a JSON stream array");
                            }
                            window.__xztStreamPayload = JSON.stringify({
                                streams: streams,
                                error: null
                            });
                        }).catch(function(error) {
                            window.__xztStreamPayload = JSON.stringify({
                                streams: [],
                                error: String(error)
                            });
                        });
                    } catch (error) {
                        window.__xztStreamPayload = JSON.stringify({
                            streams: [],
                            error: String(error)
                        });
                    }
                    "started";
                """.trimIndent()
                evaluate(webView, bootstrap)

                while (true) {
                    val encodedPayload = evaluate(
                        webView,
                        "window.__xztStreamPayload === undefined ? \"pending\" : window.__xztStreamPayload"
                    )
                    val payload = encodedPayload
                        ?.takeIf { it != "null" }
                        ?.let { JSONArray("[$it]").optString(0) }
                    if (payload != null && payload != "pending") {
                        val response = JSONObject(payload)
                        val error = response.optString("error").takeIf { it.isNotBlank() && it != "null" }
                        if (error != null) {
                            throw IllegalStateException("Provider stream resolution failed: $error")
                        }
                        return@withContext response.optJSONArray("streams")?.toString() ?: "[]"
                    }
                    delay(POLL_INTERVAL_MS)
                }
                @Suppress("UNREACHABLE_CODE")
                error("Provider stream resolution did not complete")
            } finally {
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    private suspend fun evaluate(webView: WebView, source: String): String? =
        suspendCancellableCoroutine { continuation ->
            webView.evaluateJavascript(source) { result ->
                if (continuation.isActive) continuation.resume(result)
            }
        }

    private companion object {
        const val EXECUTION_TIMEOUT_MS = 20_000L
        const val POLL_INTERVAL_MS = 100L
    }
}
