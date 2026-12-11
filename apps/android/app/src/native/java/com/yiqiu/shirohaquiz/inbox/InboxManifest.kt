package com.yiqiu.shirohaquiz.inbox

import org.json.JSONObject

/**
 * `workspace_import_manifest.json`：记录每个已导入文件的 `lastModified`。
 *
 * 只靠时间戳判重（不比对哈希）：文件通常是用户从电脑同步过来的，
 * 「同一个名字 + 同一个修改时间」就等价于「没动过」，符合直觉且成本最低。
 */
object InboxManifest {

    const val FILE_NAME = "workspace_import_manifest.json"
    private const val VERSION = 1

    data class Entry(
        val lastModified: Long,
        val importedAt: Long,
        val importCount: Int
    )

    fun parse(raw: String?): MutableMap<String, Entry> {
        if (raw.isNullOrBlank()) return mutableMapOf()
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return mutableMapOf()
        val files = root.optJSONObject("files") ?: return mutableMapOf()
        return buildMap {
            files.keys().forEach { name ->
                val item = files.optJSONObject(name) ?: return@forEach
                put(
                    name,
                    Entry(
                        lastModified = item.optLong("lastModified", 0L),
                        importedAt = item.optLong("importedAt", 0L),
                        importCount = item.optInt("importCount", 1)
                    )
                )
            }
        }.toMutableMap()
    }

    fun render(entries: Map<String, Entry>): String {
        val files = JSONObject()
        entries.toSortedMap().forEach { (name, entry) ->
            files.put(
                name,
                JSONObject()
                    .put("lastModified", entry.lastModified)
                    .put("importedAt", entry.importedAt)
                    .put("importCount", entry.importCount)
            )
        }
        return JSONObject()
            .put("version", VERSION)
            .put("files", files)
            .toString(2)
    }

    /** 是否要重新导入：文件没记录过，或修改时间变了。 */
    fun shouldImport(fileName: String, lastModified: Long, entries: Map<String, Entry>): Boolean {
        val existing = entries[fileName] ?: return true
        return existing.lastModified != lastModified
    }

    fun nextEntry(
        fileName: String,
        lastModified: Long,
        now: Long,
        entries: Map<String, Entry>
    ): Entry {
        val previous = entries[fileName]
        return Entry(
            lastModified = lastModified,
            importedAt = now,
            importCount = (previous?.importCount ?: 0) + 1
        )
    }
}