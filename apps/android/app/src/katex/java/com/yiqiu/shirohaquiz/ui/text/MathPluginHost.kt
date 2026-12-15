package com.yiqiu.shirohaquiz.ui.text

import android.webkit.JavascriptInterface
import com.yiqiu.shirohaquiz.core.logging.AppLog
import android.webkit.WebView
import org.json.JSONObject

/** 一个插件文件（CSS 或 JS）的内容。 */
internal data class PluginAsset(val name: String, val content: String)

/** 一轮注入所需的插件集合。CSS 合并成一段，JS 逐个包裹执行。 */
internal data class PluginBundle(
    val css: List<PluginAsset> = emptyList(),
    val js: List<PluginAsset> = emptyList()
) {
    val isEmpty: Boolean get() = css.isEmpty() && js.isEmpty()

    companion object {
        val EMPTY = PluginBundle()
    }
}

/**
 * 插件与原生之间的桥。实现放在 native 源集（[com.yiqiu.shirohaquiz.plugins.QuizPluginBridge]），
 * 这里只留接口，保证 katex 源集不反向依赖业务层，lite flavor 也能编译。
 */
internal interface PluginBridge {
    /** 当前题目（或最近一次练习题目）的 JSON；没有题目时返回 `{"question":null}`。 */
    fun getQuestionData(): String

    /** 插件上报的真实单题耗时，写回 review_log；返回是否写入成功。 */
    fun reportDuration(durationMs: Long): Boolean

    fun playSound(type: String)

    fun triggerHaptic()

    fun showToast(message: String)

    /** 插件写一条日志（Round 12.1）；长度由实现截断，防止插件刷屏写爆日志文件。 */
    fun log(level: String, message: String)
}

/**
 * 插件宿主：注入脚本 + 暴露 `window.ShirohaBridge`。
 *
 * 注入时机是 `onPageFinished`（KaTeX 页面与字体就绪），每个 WebView 只注入一次；
 * 每个 CSS/JS 文件各自包一层 try-catch，单个插件抛错不影响其它插件与公式渲染。
 */
internal object MathPluginHost {

    @Volatile
    var bridge: PluginBridge? = null

    /** 由 UI 层提供（读工作区 SAF 目录或 assets/plugins）。 */
    @Volatile
    var loader: (() -> PluginBundle)? = null

    @Volatile
    var enabled: Boolean = true

    @Volatile
    private var cached: PluginBundle? = null

    fun bundle(): PluginBundle {
        cached?.let { return it }
        val loaded = runCatching { loader?.invoke() ?: PluginBundle.EMPTY }.getOrDefault(PluginBundle.EMPTY)
        cached = loaded
        return loaded
    }

    /** 工作区换目录、插件文件改动后调用，下次注入重新读取。 */
    fun invalidate() {
        cached = null
    }

    /** 由 [MathWebView] 在页面就绪时调用：先装钩子，再注入插件。 */
    fun inject(webView: WebView) {
        if (!enabled) return
        runCatching { webView.evaluateJavascript(PluginInjection.BOOTSTRAP, null) }
            .onFailure { AppLog.w("Plugin", "注入插件钩子失败", it) }
        val script = PluginInjection.buildScript(bundle()) ?: return
        runCatching { webView.evaluateJavascript(script, null) }
            .onFailure { AppLog.w("Plugin", "注入插件脚本失败", it) }
    }

    /**
     * 交卷后把「这题对不对」广播给所有活着的公式页。
     *
     * 选项是 Compose 原生的，插件在 WebView 里看不到点击；因此胜负由原生判定后回调，
     * 插件通过 `window.ShirohaPlugin.onAnswer(fn)` 订阅。
     */
    fun notifyAnswer(correct: Boolean) {
        if (!enabled) return
        MathWebViewPool.notifyAnswer(correct)
    }

    /** JS 侧通过 `window.ShirohaBridge.xxx()` 访问到的那张表。 */
    internal class JsBridge {
        @JavascriptInterface
        fun getQuestionData(): String =
            runCatching { bridge?.getQuestionData() }.getOrNull() ?: """{"question":null}"""

        @JavascriptInterface
        fun reportDuration(durationMs: Long): Boolean =
            runCatching { bridge?.reportDuration(durationMs.coerceAtLeast(0L)) ?: false }.getOrDefault(false)

        @JavascriptInterface
        fun playSound(type: String) {
            runCatching { bridge?.playSound(type) }
        }

        @JavascriptInterface
        fun triggerHaptic() {
            runCatching { bridge?.triggerHaptic() }
        }

        @JavascriptInterface
        fun showToast(message: String) {
            runCatching { bridge?.showToast(message) }
        }

        @JavascriptInterface
        fun log(level: String, message: String) {
            runCatching { bridge?.log(level, message) }
        }
    }

    const val JS_BRIDGE_NAME = "ShirohaBridge"
}

/** 纯函数：把插件包编译成一段可安全注入的脚本（可单测）。 */
internal object PluginInjection {

    /** 插件钩子引导脚本：无论有没有插件都先装好，插件只往上面挂回调。 */
    val BOOTSTRAP: String = """
        window.ShirohaPlugin = window.ShirohaPlugin || {
          _handlers: [],
          onAnswer: function (fn) { try { this._handlers.push(fn); } catch (e) {} },
          emitAnswer: function (ok) {
            for (var i = 0; i < this._handlers.length; i++) {
              try { this._handlers[i](!!ok); } catch (e) {}
            }
          }
        };
    """.trimIndent()

    fun buildScript(bundle: PluginBundle): String? {
        if (bundle.isEmpty) return null
        val builder = StringBuilder("(function(){try{\n")
        if (bundle.css.isNotEmpty()) {
            val merged = bundle.css.joinToString("\n") { "/* ${it.name} */\n${it.content}" }
            builder.append("var s=document.createElement('style');s.setAttribute('data-shiroha-plugin','1');")
                .append("s.textContent=").append(JSONObject.quote(merged))
                .append(";(document.head||document.documentElement).appendChild(s);\n")
        }
        builder.append("}catch(e){}\n")
        bundle.js.forEach { asset ->
            builder.append("try{(function(){/* ").append(asset.name).append(" */\n")
                .append(asset.content)
                .append("\n})();}catch(e){}\n")
        }
        builder.append("})();")
        return builder.toString()
    }
}