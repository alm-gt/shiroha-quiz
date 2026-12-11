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

/** 一次预取任务：目标布局键 + 已构建好的注入脚本。 */
internal data class MathPrefetchTarget(
    val key: MathRenderLayout,
    val script: String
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

/** 预取用的「脱离屏幕」渲染器：借池里的 WebView 渲一遍，只取高度写缓存。 */
internal class MathWebPrefetcher(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val controller = MathPrefetchController(scope, maxDepth = PREFETCH_DEPTH) { target ->
        renderDetached(target)
    }

    private suspend fun renderDetached(target: MathPrefetchTarget) {
        val webView = MathWebViewPool.obtain(context) ?: return
        suspendCancellableCoroutine { cont ->
            var settled = false
            fun finish() {
                if (settled) return
                settled = true
                MathWebViewPool.recycle(webView)
                if (cont.isActive) cont.resume(Unit)
            }
            cont.invokeOnCancellation { finish() }
            try {
                webView.renderDetached(target.script, MathRenderSequence.next()) { result ->
                    result?.let { MathHeightCache.put(target.key, it.heightPx) }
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
                val script = MathRenderPayload.buildBoundedScript(key, PREFETCH_GENERATION) ?: return@forEach
                prefetcher.controller.request(MathPrefetchTarget(key, script))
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