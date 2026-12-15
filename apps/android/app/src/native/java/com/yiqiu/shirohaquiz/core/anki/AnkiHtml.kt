package com.yiqiu.shirohaquiz.core.anki

// Anki 的字段是 HTML，而 Shiroha Quiz 的题干与解析是 Markdown 风格加 LaTeX。
// 转换只做必要的几件事：块级标签变换行、img 与 audio 换成 Markdown 引用、
// Anki 的数学标记换成美元符号包裹的行内公式、其余标签剥掉、实体解码。
// 不追求像素级还原，把 HTML 原样塞进题库反而会污染 KaTeX 渲染。

object AnkiHtml {

    private val MATH_TAG = Regex("\\[\\$\\](.*?)\\[/\\$\\]", RegexOption.DOT_MATCHES_ALL)
    private val LATEX_TAG = Regex("\\[latex\\](.*?)\\[/latex\\]", RegexOption.DOT_MATCHES_ALL)
    private val IMG_TAG = Regex("<img[^>]*?src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>", RegexOption.IGNORE_CASE)
    private val AUDIO_TAG = Regex("<audio[^>]*?src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(?:.*?</audio>)?", RegexOption.IGNORE_CASE)
    private val BLOCK_TAG = Regex(
        "</?(?:div|p|li|ul|ol|table|tr|h[1-6]|blockquote|pre|section|article)\\b[^>]*>",
        RegexOption.IGNORE_CASE
    )
    private val BR_TAG = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val ANY_TAG = Regex("<[^>]+>")
    private val MULTI_BLANK = Regex("\\n{3,}")

    /**
     * @param resolveMedia 把 Anki 里的媒体文件名（可能是 `img.jpg`，也可能是数字别名）解析成本地绝对路径；
     *                     返回 null 表示媒体没被解出来，此时引用直接丢弃而不是留下断链。
     */
    fun toMarkdown(html: String, resolveMedia: (String) -> String? = { null }): String {
        if (html.isBlank()) return ""
        var text = html
        text = MATH_TAG.replace(text) { "\$" + it.groupValues[1].trim() + "\$" }
        text = LATEX_TAG.replace(text) { "\$" + it.groupValues[1].trim() + "\$" }
        text = IMG_TAG.replace(text) { match ->
            val path = resolveMedia(match.groupValues[1].trim())
            if (path == null) "" else "![](${fileUri(path)})"
        }
        text = AUDIO_TAG.replace(text) { match ->
            val path = resolveMedia(match.groupValues[1].trim())
            if (path == null) "" else "[音频](${fileUri(path)})"
        }
        text = BR_TAG.replace(text, "\n")
        text = BLOCK_TAG.replace(text, "\n")
        text = ANY_TAG.replace(text, "")
        text = decodeEntities(text)
        text = text.replace("\r\n", "\n").replace('\r', '\n')
        text = text.lines().joinToString("\n") { it.trim() }
        text = MULTI_BLANK.replace(text, "\n\n")
        return text.trim()
    }

    fun plainText(html: String): String =
        toMarkdown(html).replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), "")
            .replace(Regex("\\$([^$]*)\\$")) { it.groupValues[1] }
            .trim()

    fun fileUri(path: String): String = "file://" + path.replace(" ", "%20")

    fun decodeEntities(value: String): String = value
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&amp;", "&")

    /** 导出时把我们的 Markdown 图片引用换成 Anki 的 `<img src>`，并交给调用方做媒体收集。 */
    fun toAnkiHtml(markdown: String, onMedia: (String) -> String?): String {
        var text = markdown
        text = Regex("!\\[[^\\]]*\\]\\((file://)?([^)]+)\\)").replace(text) { match ->
            val rawPath = match.groupValues[2].replace("%20", " ")
            val mediaName = onMedia(rawPath)
            if (mediaName == null) "" else "<img src=\"$mediaName\">"
        }
        text = text.replace("\r\n", "\n").replace("\n", "<br>")
        return text
    }
}
