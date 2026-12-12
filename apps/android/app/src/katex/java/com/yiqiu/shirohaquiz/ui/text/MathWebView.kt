package com.yiqiu.shirohaquiz.ui.text

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.IOException

internal data class MathRenderResult(
    val heightPx: Int,
    val overflow: Boolean,
    val scrollWidthPx: Int,
    /** 首次渲染时回传的 `#root.innerHTML`（用于 DOM 缓存）；命中缓存或未请求时为 null。 */
    val html: String? = null
)

/**
 * 只负责「排版渲染」的 WebView：不接收任何触摸事件，不加载任何网络资源。
 *
 * 关键约束：
 * 1. 触摸事件全部返回 false，让手势回到 Compose，保证 LazyColumn 滚动与选项点击都不受影响。
 * 2. 所有请求都由 WebViewClient 拦截，只允许读 `assets/katex/`，
 *    其它请求一律返回空响应，因此离线可用且不可能访问 CDN。
 * 3. 题目文本以 `textContent` 与 JSON 字符串形式注入，绝不拼 HTML，不执行题库内容里的脚本。
 */
internal class MathWebView private constructor(context: Context) : WebView(context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var pageReady = false
    private var pluginsInjected = false
    private var loadRequested = false
    private var pendingScript: String? = null
    private var pendingGeneration = 0
    private var pendingCallback: ((MathRenderResult?) -> Unit)? = null
    private var scriptSucceeded = false
    private var measurement: MathRenderResult? = null
    private var publishedMeasurement: MathRenderResult? = null
    /** JS 回传的 DOM 快照，等测量结果一起交出去。 */
    private var pendingHtml: String? = null
    private val renderTimeout = Runnable { fail("math page or render timed out") }

    var isDisposed = false
        private set

    private val bridge = Bridge()

    @SuppressLint("SetJavaScriptEnabled")
    private fun configure() {
        setBackgroundColor(Color.TRANSPARENT)
        overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        // 禁止 WebView 参与嵌套滚动，横向滚动统一由 Compose 的 scrollState 驱动。
        isNestedScrollingEnabled = false
        // 长按取词要求可聚焦、可长按；触摸默认仍然全部交还 Compose（见 onTouchEvent）。
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = false
        isLongClickable = true
        isHapticFeedbackEnabled = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100
            loadWithOverviewMode = false
            useWideViewPort = false
            mediaPlaybackRequiresUserGesture = true
            // 用 LOAD_DEFAULT 而不是 LOAD_NO_CACHE：配合下面给 KaTeX 静态资源返回的强缓存头，
            // Chromium 才能把 JS 的 V8 编译缓存（code cache）与解析结果复用到下一次冷启动。
            cacheMode = WebSettings.LOAD_DEFAULT
            javaScriptCanOpenWindowsAutomatically = false
            setGeolocationEnabled(false)
        }

        addJavascriptInterface(bridge, JS_BRIDGE_NAME)
        addJavascriptInterface(MathPluginHost.JsBridge(), MathPluginHost.JS_BRIDGE_NAME)

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean = true

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse {
                val uri = request?.url
                return if (uri != null && isLocalAsset(uri)) {
                    loadLocalAsset(uri) ?: emptyResponse(404, "Not Found")
                } else {
                    emptyResponse(403, "Forbidden")
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (isDisposed || url != PAGE_URL) return
                pageReady = true
                // 页面（含 KaTeX 字体）就绪后再注入插件，保证 CSS/JS 能改到已排版的内容
                if (!pluginsInjected) {
                    pluginsInjected = true
                    MathPluginHost.inject(view ?: this@MathWebView)
                }
                flushPending()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame || isLocalAsset(request.url)) {
                    fail("math page or asset failed to load (${error.errorCode})")
                }
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: WebResourceResponse
            ) {
                if (request.isForMainFrame || isLocalAsset(request.url)) {
                    fail("math page or asset returned HTTP ${errorResponse.statusCode}")
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                fail("math WebView renderer exited")
                return true
            }
        }
    }

    private fun isLocalAsset(uri: Uri): Boolean =
        uri.scheme == "https" &&
            uri.host.equals(ASSET_HOST, ignoreCase = true) &&
            uri.path.orEmpty().startsWith("/$ASSET_PREFIX") &&
            !uri.path.orEmpty().contains("..")

    private fun loadLocalAsset(uri: Uri): WebResourceResponse? {
        val path = uri.path.orEmpty().trimStart('/')
        return try {
            val stream = context.assets.open(path)
            val mime = mimeTypeOf(path)
            WebResourceResponse(
                mime,
                if (isTextMime(mime)) "utf-8" else null,
                200,
                "OK",
                mapOf("Cache-Control" to IMMUTABLE_CACHE_CONTROL),
                stream
            )
        } catch (e: IOException) {
            Log.w(TAG, "asset missing: $path", e)
            null
        }
    }

    private fun emptyResponse(status: Int, reason: String): WebResourceResponse {
        return WebResourceResponse(
            "text/plain", "utf-8", status, reason, emptyMap(), ByteArrayInputStream(ByteArray(0))
        )
    }

    private fun mimeTypeOf(path: String): String {
        return when {
            path.endsWith(".html", true) -> "text/html"
            path.endsWith(".css", true) -> "text/css"
            path.endsWith(".js", true) -> "application/javascript"
            path.endsWith(".woff2", true) -> "font/woff2"
            path.endsWith(".woff", true) -> "font/woff"
            path.endsWith(".ttf", true) -> "font/ttf"
            path.endsWith(".json", true) -> "application/json"
            else -> "application/octet-stream"
        }
    }

    private fun isTextMime(mime: String): Boolean {
        return mime.startsWith("text/") || mime.contains("javascript") || mime.contains("json")
    }

    /**
     * 是否处于「文本选择模式」。
     *
     * 平时 WebView 完全不碰触摸：事件全部回到 Compose，LazyColumn 滚动与选项点击不受影响。
     * 只有 Compose 侧识别出**长按**并调用 [beginTextSelection] 之后，WebView 才开始接收触摸，
     * 用来拖动系统给出的选择手柄；手指抬起即退出该模式，下一次触摸重新交还 Compose。
     */
    @Volatile
    private var textSelectionMode = false

    /** 由 Compose 在识别到长按后调用：进入选择模式并就地触发系统长按选词。 */
    fun beginTextSelection(x: Float, y: Float): Boolean {
        textSelectionMode = true
        requestFocus()
        return runCatching { performLongClick(x, y) }.getOrDefault(false)
    }

    fun endTextSelection() {
        textSelectionMode = false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!textSelectionMode) return false
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            textSelectionMode = false
        }
        return super.onTouchEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        if (textSelectionMode) super.dispatchTouchEvent(event) else false

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        flushPending()
    }

    /**
     * 预热：只把 KaTeX 页面与字体加载进 WebView，不渲染任何文本。
     * 取用时 `pageReady` 已经为 true，第一次 [render] 只需一次 `evaluateJavascript`，省掉整页加载。
     */
    /** 把交卷结果发给页面里的插件钩子。 */
    fun emitAnswer(correct: Boolean) {
        if (isDisposed || !pageReady) return
        runCatching {
            evaluateJavascript(
                "window.ShirohaPlugin && window.ShirohaPlugin.emitAnswer(${if (correct) "true" else "false"});",
                null
            )
        }
    }

    fun preparePage() {
        if (isDisposed || loadRequested) return
        loadRequested = true
        runCatching { loadUrl(PAGE_URL) }.onFailure { fail("failed to preload math page", it) }
    }

    fun render(script: String, generation: Int, callback: (MathRenderResult?) -> Unit) {
        if (isDisposed) {
            callback(null)
            return
        }
        pendingCallback = callback
        if (generation == pendingGeneration) return

        pendingGeneration = generation
        pendingScript = script
        scriptSucceeded = false
        measurement = null
        publishedMeasurement = null
        mainHandler.removeCallbacks(renderTimeout)
        mainHandler.postDelayed(renderTimeout, RENDER_TIMEOUT_MS)
        if (!loadRequested) {
            loadRequested = true
            runCatching { loadUrl(PAGE_URL) }
                .onFailure { fail("failed to load math page", it) }
        }
        flushPending()
    }

    private fun flushPending() {
        val script = pendingScript ?: return
        if (!pageReady || !isAttachedToWindow) return
        val generation = pendingGeneration
        pendingScript = null
        runCatching {
            evaluateJavascript(script) { reply ->
                if (generation == pendingGeneration && !isDisposed) {
                    if (reply == "true") {
                        scriptSucceeded = true
                        publishMeasurement()
                    } else {
                        fail("math render script did not complete")
                    }
                }
            }
        }.onFailure { fail("failed to run math render script", it) }
    }

    private fun deliverResult(generation: Int, result: MathRenderResult) {
        if (generation != pendingGeneration || isDisposed || result.heightPx <= 0) return
        measurement = result
        publishMeasurement()
    }

    private fun publishMeasurement() {
        val result = measurement ?: return
        if (!scriptSucceeded || result == publishedMeasurement) return
        publishedMeasurement = result
        val html = pendingHtml
        pendingHtml = null
        mainHandler.removeCallbacks(renderTimeout)
        pendingCallback?.invoke(result.copy(html = html))
    }

    private fun fail(message: String, cause: Throwable? = null) {
        if (isDisposed) return
        Log.w(TAG, message, cause)
        val callback = pendingCallback
        dispose()
        callback?.invoke(null)
    }

    private fun resetRender() {
        mainHandler.removeCallbacks(renderTimeout)
        pendingHtml = null
        pendingScript = null
        pendingCallback = null
        pendingGeneration = 0
        measurement = null
        publishedMeasurement = null
        scriptSucceeded = false
    }

    /** 归还到复用池之前调用：清空页面内容，避免下一个使用位置先闪出旧公式。 */
    fun prepareForReuse() {
        resetRender()
        endTextSelection()
        clearFocus()
        if (pageReady) {
            runCatching {
                evaluateJavascript("document.getElementById('root').textContent='';", null)
            }.onFailure { fail("failed to clear math page", it) }
        }
    }

    fun dispose() {
        if (isDisposed) return
        isDisposed = true
        resetRender()
        runCatching { stopLoading() }
        (parent as? android.view.ViewGroup)?.removeView(this)
        runCatching { destroy() }
    }

    private inner class Bridge {
        /** JS 侧在测量前先回传 DOM（仅首渲染请求），拿到就暂存，随测量结果一起交给调用方。 */
        @JavascriptInterface
        fun onRenderedHtml(generation: Int, html: String) {
            mainHandler.post {
                if (generation == pendingGeneration && !isDisposed) {
                    pendingHtml = html.takeIf { it.isNotBlank() }
                }
            }
        }

        @JavascriptInterface
        fun onRenderFinished(
            generation: Int,
            heightPx: Int,
            overflow: Int,
            scrollWidthPx: Int
        ) {
            mainHandler.post {
                deliverResult(
                    generation,
                    MathRenderResult(
                        heightPx = heightPx,
                        overflow = overflow != 0,
                        scrollWidthPx = scrollWidthPx
                    )
                )
            }
        }
    }

    companion object {
        private const val TAG = "ShirohaMath"
        private const val RENDER_TIMEOUT_MS = 5_000L
        private const val JS_BRIDGE_NAME = "ShirohaMath"
        private const val ASSET_HOST = "shiroha.math"
        private const val ASSET_PREFIX = "katex/"
        private const val PAGE_PATH = "katex/shiroha-math.html"
        /** KaTeX 的 JS/CSS/字体在 APK 内永不变更，允许 Chromium 长期复用（含 V8 code cache）。 */
        private const val IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable"
        private val PAGE_URL = "https://$ASSET_HOST/$PAGE_PATH"

        fun create(context: Context): MathWebView? {
            var view: MathWebView? = null
            return runCatching {
                MathWebView(context).also {
                    view = it
                    it.configure()
                }
            }.onFailure {
                Log.w(TAG, "unable to create math webview", it)
                view?.dispose()
            }.getOrNull()
        }
    }
}
