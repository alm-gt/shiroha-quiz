package com.yiqiu.shirohaquiz.ui.text

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/** 一次预取任务：目标布局键 + 已构建好的注入脚本。 */
internal data class MathPrefetchTarget(
    val key: MathRenderLayout,
    val script: String,
    /** 原始文本：渲染成功后据此把 DOM 结果写进 MathDomCache（带默认值，单测构造时无需关心）。 */
    val text: String = ""
)

/**
 * 预取调度器（可单测的核心）。
 *
 * 三条硬规则：
 * 1. **深度受限**：同时最多 [maxDepth] 个任务在飞，超出直接丢弃，绝不排队堆积；
 * 2. **可取消**：滑出窗口立即 [cancel]，协程被取消 → 渲染回调作废，不再写高度缓存；
 * 3. **不重入**：同一个布局键在飞时重复 [request] 只返回 false，不会出现两个 WebView 抢同一段文本。
 */
internal class MathPrefetchController(
    private val scope: CoroutineScope,
    private val maxDepth: Int = 2,
    private val renderer: suspend (MathPrefetchTarget) -> Unit
) {
    private val jobs = LinkedHashMap<MathRenderLayout, Job>()

    val inFlight: Int get() = jobs.size

    fun isInFlight(key: MathRenderLayout): Boolean = jobs.containsKey(key)

    fun request(target: MathPrefetchTarget): Boolean {
        if (jobs.size >= maxDepth) return false
        if (jobs.containsKey(target.key)) return false
        // 已经有高度缓存就不用再渲一遍
        if (MathHeightCache.get(target.key) > 0) return false
        // UNDISPATCHED：立刻进入渲染器，占用名额与「已开始」状态同步可见，取消语义也更直观
        val job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                renderer(target)
            } finally {
                jobs.remove(target.key)
            }
        }
        jobs[target.key] = job
        return true
    }

    fun cancel(key: MathRenderLayout) {
        jobs.remove(key)?.cancel()
    }

    /** 滑出窗口时调用：保留 [keep] 里的任务，其余立刻取消。 */
    fun cancelOutside(keep: Set<MathRenderLayout>) {
        val stale = jobs.keys.filterNot { it in keep }
        stale.forEach { key -> jobs.remove(key)?.cancel() }
    }

    fun cancelAll() {
        jobs.values.toList().forEach { it.cancel() }
        jobs.clear()
    }
}

/**
 * 预取宿主：刷题页里那个 1x1、完全透明的 AndroidView 容器。
 *
 * 为什么必须真实挂载：Chromium 对未 attach 到窗口的 WebView 会挂起渲染/栅格化，
 * 之前的「脱离窗口渲染」只能拿到排版盒模型，字体与绘制并未真正完成。
 * 这里把预取 WebView 真正 addView 进一个 1dp 大小、被父级 clip 掉的容器，
 * 系统认为它在屏幕上，于是完整排版 + 光栅化；容器只有像素级可见，用户看不到。
 */
internal object MathOffscreenHost {
    private var host: java.lang.ref.WeakReference<android.view.ViewGroup>? = null

    fun attach(container: android.view.ViewGroup) {
        host = java.lang.ref.WeakReference(container)
    }

    fun detach(container: android.view.ViewGroup) {
        if (host?.get() === container) host = null
    }

    fun view(): android.view.ViewGroup? = host?.get()?.takeIf { it.isAttachedToWindow }
}

/** 预取渲染器：借池里的 WebView，挂到离屏宿主上真实渲染，只取高度写缓存。 */
internal class MathWebPrefetcher(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val density = context.resources.displayMetrics.density
    val controller = MathPrefetchController(scope, maxDepth = PREFETCH_DEPTH) { target ->
        renderAttached(target)
    }

    private suspend fun renderAttached(target: MathPrefetchTarget) {
        val host = MathOffscreenHost.view() ?: return
        val webView = MathWebViewPool.obtain(context) ?: return
        val widthPx = (target.key.widthDp * density).toInt().coerceAtLeast(1)
        val params = android.view.ViewGroup.LayoutParams(widthPx, OFFSCREEN_HEIGHT_PX)
        suspendCancellableCoroutine { cont ->
            var settled = false
            fun finish() {
                if (settled) return
                settled = true
                runCatching { host.removeView(webView) }
                MathWebViewPool.recycle(webView)
                if (cont.isActive) cont.resume(Unit)
            }
            cont.invokeOnCancellation { finish() }
            try {
                host.addView(webView, params)
                webView.render(target.script, MathRenderSequence.next()) { result ->
                    if (result != null) {
                        MathHeightCache.put(target.key, result.heightPx)
                        // JS 已把 DOM 随测量一起带回：预渲染同时完成「预热高度 + 补齐 DOM 缓存」
                        result.html?.let { html ->
                            com.yiqiu.shirohaquiz.core.text.MathDomCache.put(context, target.text, html)
                        }
                    }
                    finish()
                }
            } catch (error: Throwable) {
                finish()
            }
        }
    }

    fun cancelAll() = controller.cancelAll()

    companion object {
        /** 预取深度：严格 1，避免离屏 WebView 堆积导致 OOM。 */
        const val PREFETCH_DEPTH = 1

        /** 离屏 WebView 的布局高度：足够放下一屏文本，超出部分会被父级 clip 掉。 */
        const val OFFSCREEN_HEIGHT_PX = 4000
    }
}

@Composable
internal fun rememberMathPrefetcher(): MathWebPrefetcher {
    val context = LocalContext.current
    return remember(context) { MathWebPrefetcher(context) }
}

/**
 * 给「即将进入屏幕」的文本预热公式高度。
 *
 * 只对含公式的文本生效；宽度取当前约束宽度，风格取调用处的文本样式，
 * 这样预取写进 [MathHeightCache] 的键与真正展示时算出的键一致，命中后直接就位。
 * 文本列表变化（切题、换页）时上一批任务立刻取消，滑出窗口不残留后台渲染。
 */
@Composable
internal fun MathPrefetchEffect(
    texts: List<String>,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 0
) {
    if (!MathRenderSettings.enabled || !MathRenderSettings.webViewEngineEnabled) return
    val prefetcher = rememberMathPrefetcher()
    val density = LocalDensity.current
    val style = LocalTextStyle.current
    val contentColor = if (color != Color.Unspecified) color
    else if (style.color != Color.Unspecified) style.color else LocalContentColor.current
    val baseFontSize = if (fontSize == TextUnit.Unspecified) style.fontSize else fontSize
    val baseLineHeight = if (lineHeight == TextUnit.Unspecified) style.lineHeight else lineHeight
    val fontSizePx = with(density) {
        baseFontSize.takeIf { it != TextUnit.Unspecified }?.let { if (it.isSp) it.value * fontScale else it.value } ?: 16f
    }
    val lineHeightPx = with(density) {
        baseLineHeight.takeIf { it != TextUnit.Unspecified }?.let { if (it.isSp) it.value * fontScale else it.value } ?: 0f
    }
    val colorArgb = contentColor.toArgb()
    val weight = (fontWeight ?: style.fontWeight ?: FontWeight.Normal).weight
    val align = (style.textAlign).toCssAlignName()

    BoxWithConstraints(modifier) {
        val widthDp = maxWidth.value
        LaunchedEffect(texts, widthDp, fontSizePx, lineHeightPx, colorArgb, weight, align, maxLines) {
            if (widthDp <= 0f) return@LaunchedEffect
            prefetcher.controller.cancelAll()
            texts.forEach { text ->
                val key = MathLayoutFactory.build(
                    text = text,
                    fontSizePx = fontSizePx,
                    lineHeightPx = lineHeightPx,
                    colorArgb = colorArgb,
                    fontWeight = weight,
                    textAlign = align,
                    maxLines = maxLines,
                    widthDp = widthDp
                ) ?: return@forEach
                // 预取代次固定为 1：预取 WebView 不复用给展示位，回调也不会与展示代次混淆。
                val script = MathRenderPayload.buildBoundedScript(
                    key,
                    PREFETCH_GENERATION,
                    // 预渲染本来就是「无命中」的那一次，顺手把 DOM 带回来自动补齐缓存
                    collectHtml = !com.yiqiu.shirohaquiz.core.text.MathDomCache.isCached(text)
                ) ?: return@forEach
                prefetcher.controller.request(MathPrefetchTarget(key, script, text))
            }
        }
        DisposableEffect(prefetcher) {
            onDispose { prefetcher.cancelAll() }
        }
        // 占位，不参与布局
        androidx.compose.foundation.layout.Spacer(Modifier)
    }
}

private const val PREFETCH_GENERATION = 1

/** 与展示路径共用同一套参数 → 同一个缓存键。 */
internal object MathLayoutFactory {
    fun build(
        text: String,
        fontSizePx: Float,
        lineHeightPx: Float,
        colorArgb: Int,
        fontWeight: Int,
        textAlign: String,
        maxLines: Int,
        widthDp: Float
    ): MathRenderLayout? {
        if (text.isBlank() || widthDp <= 0f) return null
        if (!LatexSegmenter.looksLikeMathSource(text)) return null
        val segments = LatexSegmenter.split(text)
        if (segments.none { it is LatexSegment.Math }) return null
        return MathRenderLayout(
            segments = segments,
            style = MathRenderStyle(
                fontSizePx = fontSizePx,
                lineHeightPx = lineHeightPx,
                colorArgb = colorArgb,
                fontWeight = fontWeight,
                textAlign = textAlign,
                maxLines = maxLines
            ),
            widthDp = widthDp
        )
    }
}

private fun androidx.compose.ui.text.style.TextAlign?.toCssAlignName(): String = when (this) {
    androidx.compose.ui.text.style.TextAlign.Center -> "center"
    androidx.compose.ui.text.style.TextAlign.Right,
    androidx.compose.ui.text.style.TextAlign.End -> "right"
    androidx.compose.ui.text.style.TextAlign.Justify -> "justify"
    else -> "left"
}
/** 测试与自检用的锚点。 */
internal const val MATH_OFFSCREEN_HOST_TAG = "shiroha-math-offscreen-host"

/**
 * 刷题页里的离屏渲染宿主：1dp 见方、完全透明、不接触摸，只为把预取 WebView 真正挂到窗口上。
 *
 * 放在题目区域之前、尺寸极小，因此不会挤动布局，也不会参与点击与滚动。
 */
@Composable
internal fun MathOffscreenRenderHost(modifier: Modifier = Modifier) {
    if (!MathRenderSettings.enabled || !MathRenderSettings.webViewEngineEnabled) return
    val density = LocalDensity.current
    val size = with(density) { 1.dp.roundToPx().coerceAtLeast(1) }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { ctx ->
            android.widget.FrameLayout(ctx).apply {
                clipChildren = true
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                isClickable = false
                isFocusable = false
                setPadding(0, 0, 0, 0)
            }
        },
        modifier = modifier
            .size(1.dp)
            .androidxAlphaZero()
            .testTag(MATH_OFFSCREEN_HOST_TAG)
            .pointerInput(Unit) { /* 吃掉指针，避免误触，也不消费事件 */ },
        update = { container ->
            // 用 px 尺寸兜底，避免某些设备上 1dp 取整为 0 导致 attach 失败
            if (container.width == 0) container.minimumWidth = size
            MathOffscreenHost.attach(container)
        },
        onRelease = { container ->
            MathOffscreenHost.detach(container)
            container.removeAllViews()
        }
    )
}

private fun Modifier.androidxAlphaZero(): Modifier = this.alpha(0f)
