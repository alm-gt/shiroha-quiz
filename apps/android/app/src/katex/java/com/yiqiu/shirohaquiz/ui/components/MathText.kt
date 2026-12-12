package com.yiqiu.shirohaquiz.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.yiqiu.shirohaquiz.ui.text.MathHeightCache
import com.yiqiu.shirohaquiz.ui.text.MathPrefetchEffect
import com.yiqiu.shirohaquiz.ui.text.MathRichText
import com.yiqiu.shirohaquiz.ui.text.MathWebViewPool

@Composable
internal fun MathText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip
) {
    MathRichText(text, modifier = modifier, style = style, color = color,
        fontWeight = fontWeight, maxLines = maxLines, overflow = overflow)
}

/**
 * 给「即将进入屏幕」的数学文本预热渲染高度（零高占位，不参与布局）。
 *
 * 用法：把下一题/下一屏的文本传进来，切题时 [MathRichText] 直接命中高度缓存与预热 WebView。
 * 文本列表一换就取消上一批任务，不会在后台堆积渲染。
 */
@Composable
internal fun MathTextPrefetch(
    texts: List<String>,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null
) {
    if (texts.isEmpty()) return
    MathPrefetchEffect(
        texts = texts,
        modifier = modifier,
        color = color,
        fontWeight = fontWeight,
        fontSize = style.fontSize,
        lineHeight = style.lineHeight
    )
}

internal fun clearMathRenderCaches() {
    MathWebViewPool.clear()
    MathHeightCache.clear()
    // DOM 缓存的失效条件是文本哈希，正常无需手删；这里是「重建渲染缓存」入口的强制清空。
    com.yiqiu.shirohaquiz.core.text.MathDomCache.clear()
}
