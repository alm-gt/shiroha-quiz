// Round 13：识别结果导出格式。
//
// 一次识别可以产出三件东西：Markdown 正文、Word 文档、图片文件夹。
// 三者各自开合，由 `MinerUSettings.exportFormats` 持久化。
package com.yiqiu.shirohaquiz.document

enum class OcrExportFormat(val key: String, val label: String) {
    MARKDOWN("md", "Markdown"),
    DOCX("docx", "Word"),
    IMAGES("images", "图片文件夹");

    companion object {
        fun ofKey(key: String): OcrExportFormat? = entries.firstOrNull { it.key == key }
    }
}

internal fun defaultExportFormatKeys(): List<String> = OcrExportFormat.values().map { it.key }

/** 导出时选中的格式集合；空集合视为「全选」，避免用户误关到什么都导不出。 */
internal fun selectedFormats(raw: List<String>): Set<OcrExportFormat> {
    val parsed = raw.mapNotNull(OcrExportFormat::ofKey).toSet()
    return parsed.ifEmpty { OcrExportFormat.entries.toSet() }
}
