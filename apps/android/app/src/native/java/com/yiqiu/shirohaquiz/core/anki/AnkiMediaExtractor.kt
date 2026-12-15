package com.yiqiu.shirohaquiz.core.anki

import java.io.File

/**
 * 把 `.apkg` 里的媒体解到本地目录。
 *
 * 限制：最多 [MAX_FILES] 个、单文件 40MB、总计 200MB。超出的直接跳过，
 * 宁愿少几张图也不愿在导入阶段把手机存储写满。
 */
object AnkiMediaExtractor {

    data class Result(
        val byName: Map<String, File>,
        val byKey: Map<String, File>,
        val truncated: Int = 0
    ) {
        fun resolve(reference: String): File? {
            val cleaned = reference.trim().substringBefore('#')
            return byName[cleaned] ?: byKey[cleaned]
        }
    }

    private const val MAX_FILES = 500
    private const val MAX_TOTAL_BYTES = 200L * 1024L * 1024L

    fun extract(archive: ApkgArchive, targetDir: File): Result {
        val byName = linkedMapOf<String, File>()
        val byKey = linkedMapOf<String, File>()
        var total = 0L
        var truncated = 0
        for ((key, name) in archive.mediaMap) {
            if (byName.size >= MAX_FILES || total > MAX_TOTAL_BYTES) {
                truncated++
                continue
            }
            val file = archive.extractMedia(key, targetDir) ?: run { truncated++; null } ?: continue
            byName[name] = file
            byKey[key] = file
            total += file.length()
        }
        return Result(byName = byName, byKey = byKey, truncated = truncated)
    }
}
