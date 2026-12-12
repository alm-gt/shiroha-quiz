package com.yiqiu.shirohaquiz.ui.text

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import com.yiqiu.shirohaquiz.core.text.HtmlRenderPolicy
import com.yiqiu.shirohaquiz.core.text.HtmlRenderSettings
import com.yiqiu.shirohaquiz.core.text.HtmlTextDetector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.viewinterop.AndroidView

/**
 * 统一的「文本 + LaTeX 公式」显示组件。
 *
 * - 不含公式时走原生 [Text]，与改造前完全一致（零额外开销）。
 * - 含公式时用离线 KaTeX（assets 内置）在一个复用 WebView 里整段排版，
 *   中文与行内公式的基线、分式、矩阵、极限等都由 KaTeX 正确处理。
 * - WebView 不可用或渲染失败时，原生文本继续显示题库原文。
 */
@Composable
internal fun MathRichText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    // 第一道闸：纯文本题（绝大多数）在这里直接落地，不做切分、不 trim、不建 WebView。
    // 定界符只有 $、\(、\[ 三种，一次 indexOf 的成本远低于创建 WebView。
    val maybeMath = remember(text) { LatexSegmenter.looksLikeMathSource(text) }
    val hasHtml = remember(text) { !maybeMath && HtmlTextDetector.containsHtml(text) }

    if (hasHtml) {
        // 富文本分支：公式优先，但没有公式时按用户选择的 HTML 策略处理
        val htmlPolicy = HtmlRenderSettings.policy
        val rendered = remember(text, htmlPolicy) {
            if (htmlPolicy == HtmlRenderPolicy.OFF) {
                null
            } else {
                HtmlAnnotatedRenderer.render(text, htmlPolicy)
            }
        }
        SelectableMathText(
            text = rendered ?: AnnotatedString(text),
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = overflow,
            style = style
        )
        return
    }

    if (!maybeMath || !MathRenderSettings.enabled) {
        SelectableMathText(
            text = AnnotatedString(
                if (!MathRenderSettings.enabled) LatexDisplayFormatter.format(text) else formatPlainMathText(text)
            ),
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = overflow,
            style = style
        )
        return
    }

    // 第二道闸：有定界符但切不出公式（例如价格 $5 与 $6）时仍走原生 Text。
    val segments = remember(text) { LatexSegmenter.split(text) }
    val hasMath = remember(segments) { segments.any { it is LatexSegment.Math } }
    if (!hasMath) {
        SelectableMathText(
            text = AnnotatedString(formatPlainMathText(text)),
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = overflow,
            style = style
        )
        return
    }

    MathWebText(
        segments = segments,
        rawText = text,
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = fontWeight,
        fontSize = fontSize,
        lineHeight = lineHeight,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = overflow
    )
}

/** 供测试断言「这段文本确实被摆进了可选区」。 */
internal const val MATH_TEXT_SELECTABLE_TAG = "shiroha-math-selectable"

/**
 * 原生文本分支统一走这里：外面套 [SelectionContainer]，长按即可选取/复制。
 *
 * 只在「这一段具体文本」外面包，绝不包 LazyColumn 或整页，避免把滚动手势一起吞掉。
 */
@Composable
private fun SelectableMathText(
    text: AnnotatedString,
    modifier: Modifier,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight?,
    textAlign: TextAlign?,
    maxLines: Int,
    overflow: TextOverflow,
    style: TextStyle
) {
    SelectionContainer(modifier = Modifier.testTag(MATH_TEXT_SELECTABLE_TAG)) {
        Text(
            text = text,
            modifier = modifier,
            color = color,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = overflow,
            style = style
        )
    }
}

@Composable
private fun MathWebText(
    segments: List<LatexSegment>,
    rawText: String,
    modifier: Modifier,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight?,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    textAlign: TextAlign?,
    maxLines: Int,
    overflow: TextOverflow
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val accessibleText = remember(rawText) {
        AnnotatedString(LatexDisplayFormatter.format(rawText).ifBlank { rawText })
    }
    var inViewport by remember { mutableStateOf(false) }
    val resolvedColor = if (color != Color.Unspecified) color
        else if (style.color != Color.Unspecified) style.color else LocalContentColor.current
    // 渲染引擎异常时的兜底色：把原始 LaTeX 以红色纯文本显示，用户能看出是回退而非排版结果
    val renderErrorColor = Color(0xFFD92D20)
    val fallback: @Composable () -> Unit = {
        SelectionContainer {
            Text(
                text = rawText,
                modifier = Modifier.clearAndSetSemantics {},
                color = color,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = fontWeight,
                textAlign = textAlign,
                maxLines = maxLines,
                overflow = overflow,
                style = style
            )
        }
    }

    val baseFontSize = if (fontSize == TextUnit.Unspecified) style.fontSize else fontSize
    val baseLineHeight = if (lineHeight == TextUnit.Unspecified) style.lineHeight else lineHeight
    val fontSizeDp = density.toCssPx(baseFontSize, 16f)
    val lineHeightDp = density.toCssPx(baseLineHeight, 0f).let { resolved ->
        if (resolved > 0f) resolved else fontSizeDp * 1.5f
    }
    val weightValue = (fontWeight ?: style.fontWeight ?: FontWeight.Normal).weight
    val alignSpec = (textAlign ?: style.textAlign).toCssAlign()
    val colorArgb = resolvedColor.toArgb()
    val clampedLines = if (maxLines in 1..Int.MAX_VALUE - 1) maxLines else 0

    val renderStyle = remember(fontSizeDp, lineHeightDp, colorArgb, weightValue, alignSpec, clampedLines) {
        MathRenderStyle(
            fontSizePx = fontSizeDp,
            lineHeightPx = lineHeightDp,
            colorArgb = colorArgb,
            fontWeight = weightValue,
            textAlign = alignSpec,
            maxLines = clampedLines
        )
    }

    BoxWithConstraints(modifier.semantics { text = accessibleText }.onGloballyPositioned {
        inViewport = !it.boundsInWindow().isEmpty
    }) {
        val placeholderHeightPx = remember(rawText, fontSizeDp, lineHeightDp, maxWidth) {
            MathPlaceholderHeight.estimateDp(
                text = rawText,
                fontSizePx = fontSizeDp,
                lineHeightPx = lineHeightDp,
                widthPx = maxWidth.value
            )
        }
        if (!inViewport) {
            fallback()
            return@BoxWithConstraints
        }
        var engineFailed by remember(context, rawText) { mutableStateOf(false) }
        if (!MathRenderSettings.webViewEngineEnabled ||
            !constraints.hasBoundedWidth || maxWidth < 8.dp
        ) {
            fallback()
            return@BoxWithConstraints
        }
        if (engineFailed) {
            // KaTeX / WebView 异常：红色纯文本显示原始 LaTeX，App 不崩溃
            SelectionContainer {
            Text(
                text = rawText,
                modifier = Modifier.clearAndSetSemantics {},
                color = renderErrorColor,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = fontWeight,
                textAlign = textAlign,
                maxLines = maxLines,
                overflow = overflow,
                style = style
            )
            }
            return@BoxWithConstraints
        }

        val layout = remember(segments, renderStyle, maxWidth) {
            MathRenderLayout(segments, renderStyle, maxWidth.value)
        }
        val generation = remember(layout) { MathRenderSequence.next() }
        // DOM 缓存命中则跳过 KaTeX：直接写回上次排版好的 innerHTML，只做一次测量。
        val cachedHtml = remember(rawText, layout) {
            com.yiqiu.shirohaquiz.core.text.MathDomCache.get(rawText)
        }
        val script = remember(generation, cachedHtml) {
            cachedHtml?.let { MathRenderPayload.buildCachedScript(layout, generation, it) }
                ?: MathRenderPayload.buildBoundedScript(layout, generation, collectHtml = true)
        }
        if (script == null) {
            fallback()
            return@BoxWithConstraints
        }
        var measurement by remember(generation) { mutableStateOf<MathRenderResult?>(null) }
        val cachedHeightDp = remember(generation) { MathHeightCache.get(layout) }
        val result = measurement
        // 渲染完成时做 120ms 淡入：配合占位高度，肉眼看不到「从空白到公式」的突变
        val webAlpha by animateFloatAsState(
            targetValue = if (result == null) 0f else 1f,
            animationSpec = tween(durationMillis = 120),
            label = "mathFadeIn"
        )
        val scrollState = key(rawText) { rememberScrollState() }

        Box(Modifier.fillMaxWidth()) {
            if (result == null) fallback()

            val overflowWidth = result?.takeIf { it.overflow }?.scrollWidthPx
            val webViewport = if (overflowWidth != null) {
                Modifier.fillMaxWidth().horizontalScroll(scrollState)
            } else {
                Modifier.fillMaxWidth()
            }
            // 手势分工（关键）：
            // - 横向拖拽：交给 horizontalScroll（Compose 自己的手势），WebView 不参与；
            // - 长按：识别成功后把这次长按「转交」给 WebView 的 performLongClick，
            //   由系统文本选择器接管，后续拖动选择手柄由 WebView 短暂接管触摸；
            // - 其它情况一律不 consume，保证父级 LazyColumn 的竖向滚动不受影响。
            val container = remember(context) { MathTextContainer(context) }
            val longPressGate = Modifier.pointerInput(layout) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val longPress = awaitLongPressOrCancellation(down.id)
                    if (longPress != null) {
                        container.currentEngine
                            ?.beginTextSelection(longPress.position.x, longPress.position.y)
                    }
                }
            }
            Box(webViewport.then(longPressGate)) {
                AndroidView(
                    factory = { container },
                    update = { target ->
                        val webView = target.ensureEngine()
                        if (webView == null) {
                            engineFailed = true
                        } else {
                            webView.render(script, generation) { measured ->
                                if (measured == null) {
                                    engineFailed = true
                                } else {
                                    measurement = measured
                                    MathHeightCache.put(layout, measured.heightPx)
                                    // 首渲染时 JS 已把 DOM 一起带回来，直接落缓存，下次同文本跳过 KaTeX。
                                    measured.html?.let { html ->
                                        com.yiqiu.shirohaquiz.core.text.MathDomCache
                                            .put(context, rawText, html)
                                    }
                                }
                            }
                        }
                    },
                    onRelease = { target -> target.releaseEngine() },
                    modifier = (overflowWidth?.let { Modifier.width(it.dp) } ?: Modifier.fillMaxWidth())
                        // 首帧给一个估算占位，避免 WebView 从 1dp 撑开导致整页抖动
                        .height(
                            (result?.heightPx
                                ?: cachedHeightDp.takeIf { it > 0 }
                                ?: placeholderHeightPx).dp
                        )
                        .alpha(webAlpha)
                )
            }
        }
    }
}

/** 容器在生命周期内只尝试一次创建，由 Compose 在失败时显示原文。 */
internal class MathTextContainer(context: Context) : FrameLayout(context) {

    private var engine: MathWebView? = null
    private var requestedEngine = false

    /** 供长按手势把事件转交给具体 WebView。 */
    val currentEngine: MathWebView? get() = engine

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    fun ensureEngine(): MathWebView? {
        if (!requestedEngine) {
            requestedEngine = true
            engine = MathWebViewPool.obtain(context)?.also {
                addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            }
        }
        return engine
    }

    fun releaseEngine() {
        val current = engine
        engine = null
        requestedEngine = false
        if (current == null) return
        removeView(current)
        MathWebViewPool.recycle(current)
    }
}

/** WebView 的 CSS 像素等价于 Compose 的 dp，因此这里换算到 dp 而非物理像素。 */
private fun Density.toCssPx(value: TextUnit, fallbackPx: Float): Float {
    if (value == TextUnit.Unspecified) return fallbackPx
    val raw = value.value
    if (raw <= 0f) return fallbackPx
    return when {
        value.isSp -> raw * fontScale
        value.isEm -> raw * (fallbackPx.takeIf { it > 0f } ?: 16f)
        else -> raw / density
    }
}

private fun TextAlign?.toCssAlign(): String = when (this) {
    TextAlign.Center -> "center"
    TextAlign.Right, TextAlign.End -> "right"
    TextAlign.Justify -> "justify"
    else -> "left"
}
