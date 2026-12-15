// Round 12.3：文件名净化，集中一处，避免再次写出「半个字符类」的正则。
//
// 历史 bug：`Regex("[\r\n/\\]")` 在 Kotlin 里对应的正则正文是 `[␍␊/\]`——
// 末尾的 `\` 把 `]` 转义掉了，字符类永远不闭合，于是 MinerU 批量任务在建任务时抛
// `PatternSyntaxException: Missing closing bracket in character class near index 3`，
// 而异常只被写进 UI 文案、没进日志，看起来就像「静默失败」。
//
// 正确写法是**正则正文** `[\r\n/\\]`，对应 Kotlin 字面量 `"[\\r\\n/\\\\]"`（四个反斜杠）。
// 这里同时把「一个反斜杠」和「两个反斜杠」都纳入非法字符集，因为 Windows 路径、
// 用户手输的文件名都可能带 `\`。
package com.yiqiu.shirohaquiz.document

internal object OcrFileName {

    /**
     * 非法字符：CR、LF、`/`、`\`。**正则正文**为 `[\r\n/\\]`。
     * 改动这里请先跑 `OcrFileNameTest`（它对 `/` 与 `\` 都有断言）。
     */
    val ILLEGAL_CHARS = Regex("[\\r\\n/\\\\]")

    private const val MAX_LENGTH = 120

    /** 任意文件名的净化：只保留一行、去掉路径分隔符，空则退回 `document`。 */
    fun sanitizeAny(value: String): String =
        value.replace(ILLEGAL_CHARS, "_").trim().take(MAX_LENGTH).ifBlank { "document" }

    /** PDF 专用：净化后再保证 `.pdf` 后缀。 */
    fun sanitizePdf(value: String): String =
        sanitizeAny(value).let { if (it.lowercase().endsWith(".pdf")) it else "$it.pdf" }
}
