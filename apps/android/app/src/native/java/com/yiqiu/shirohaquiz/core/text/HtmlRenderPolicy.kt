package com.yiqiu.shirohaquiz.core.text

/**
 * 富文本渲染策略。
 *
 * 题库来源五花八门：有的题干带 `<b>`/`<br>`，有的干脆整段是 HTML 表格。
 * 这里给用户一个全局开关，决定这些标签怎么处理。
 */
enum class HtmlRenderPolicy(val key: String, val label: String, val summary: String) {
    /** 智能（默认）：识别常见排版标签，表格降级成多行文本，图片位置留占位。 */
    SMART("smart", "智能", "识别粗体、斜体、上下标、换行、颜色等标签，表格转成分行文本"),

    /** 轻量：只处理最基础的少量标签，其余标签按原文显示，解析开销最小。 */
    LIGHT("light", "轻量", "只处理粗体、斜体、下划线、上下标与换行，其余标签原样显示"),

    /** 关闭：完全不解析，直接显示源码，便于核对排版问题。 */
    OFF("off", "关闭", "不解析 HTML，直接显示原始文本");

    companion object {
        fun fromKey(key: String?): HtmlRenderPolicy =
            entries.firstOrNull { it.key == key } ?: SMART
    }
}

/** 全局渲染设置的运行时镜像，由 QuizRepository 在启动与设置变更时写入。 */
object HtmlRenderSettings {
    @Volatile
    var policy: HtmlRenderPolicy = HtmlRenderPolicy.SMART
}

/** HTML 探测与分类。纯字符串扫描，不发散、不建对象。 */
object HtmlTextDetector {

    /** 任意形如 `<tag ...>` 的片段都算 HTML。 */
    private val TAG = Regex("""<\s*/?\s*[a-zA-Z][^>]*>""")

    /** 需要按块状结构处理的标签（表格、图片、列表、代码块）。 */
    private val COMPLEX = Regex(
        """<\s*(table|thead|tbody|tr|td|th|img|svg|iframe|video|audio|pre|ul|ol|li)\b""",
        RegexOption.IGNORE_CASE
    )

    fun containsHtml(text: String): Boolean =
        text.isNotEmpty() && text.indexOf('<') >= 0 && TAG.containsMatchIn(text)

    /** 是否含有必须降级处理（无法用行内样式表达）的标签。 */
    fun containsComplexHtml(text: String): Boolean =
        text.contains('<') && COMPLEX.containsMatchIn(text)
}