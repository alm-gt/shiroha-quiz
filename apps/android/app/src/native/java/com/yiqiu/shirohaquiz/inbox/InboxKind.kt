package com.yiqiu.shirohaquiz.inbox

import java.util.Locale

/**
 * 工作区 Inbox 的格式路由。
 *
 * 只处理「纯本地可解析」的格式。`.pdf` 被明确排除：它只能靠在线 AI 识别，
 * 在后台静默跑会把网络超时、额度与费用的不确定性塞进冷启动，收益远小于风险。
 */
enum class InboxKind(val extensions: List<String>, val label: String) {
    TEXT(listOf("txt", "md", "csv"), "纯文本"),
    JSON(listOf("json"), "JSON 备份"),
    OFFICE(listOf("xlsx", "docx"), "Office 文档");

    companion object {
        const val EXCLUDED_EXTENSION = "pdf"

        val SUPPORTED_EXTENSIONS: List<String> = entries.flatMap { it.extensions }

        fun of(fileName: String): InboxKind? {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return entries.firstOrNull { ext in it.extensions }
        }

        fun isExcluded(fileName: String): Boolean =
            fileName.substringAfterLast('.', "").equals(EXCLUDED_EXTENSION, ignoreCase = true)
    }
}