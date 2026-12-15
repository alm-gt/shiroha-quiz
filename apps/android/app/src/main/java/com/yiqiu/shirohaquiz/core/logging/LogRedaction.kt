package com.yiqiu.shirohaquiz.core.logging

/**
 * 日志脱敏（Round 12.1）。
 *
 * 目标只有一个：**日志文件可以离线交出去**。因此不做「尽量保留可读性」的取舍，
 * 凡是长得像凭据的片段一律替换成 `***`；宁可多遮不可漏遮。
 *
 * 覆盖的形态：
 * - `Authorization: Bearer xxx`、裸 `Bearer xxx`
 * - `token=xxx` / `token: xxx` / `"token":"xxx"` / `"password": "xxx"`
 * - `apiKey`、`api_key`、`secret`、`access_key`、`webdav password`
 * - 裸 JWT（`eyJ...` 三段式），MinerU Token 就是这种形态
 */
object LogRedaction {

    private const val MASK = "***"

    private val bearer = Regex("(?i)(bearer\\s+)[A-Za-z0-9._~+/=\\-]{6,}")
    private val authHeader = Regex("(?i)(authorization\\s*[:=]\\s*)(?!bearer)[^\\s,;\"'}]+")
    private val quotedSecret = Regex(
        "(?i)(\"(?:token|access_token|refresh_token|password|passwd|api_?key|secret|access_key|client_secret)\"\\s*:\\s*)\"[^\"]*\""
    )
    private val bareSecret = Regex(
        "(?i)(\\b(?:token|access_token|refresh_token|password|passwd|api_?key|secret|access_key|client_secret)\\b\\s*[=:]\\s*)(?!\\s*\\*\\*\\*)[^\\s,;\\\"'}\\]]+"
    )
    private val jwt = Regex("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{4,}")

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var result = bearer.replace(text) { "${it.groupValues[1]}$MASK" }
        result = authHeader.replace(result) { "${it.groupValues[1]}$MASK" }
        result = quotedSecret.replace(result) { "${it.groupValues[1]}\"$MASK\"" }
        result = bareSecret.replace(result) { "${it.groupValues[1]}$MASK" }
        result = jwt.replace(result, MASK)
        return result
    }
}
