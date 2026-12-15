package com.yiqiu.shirohaquiz.core.anki

import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile

/**
 * `.apkg` 读取器（Round 12）。
 *
 * `.apkg` 本质上是一个 ZIP：`collection.anki2`（SQLite 库）+ 若干以数字命名的媒体文件 +
 * 一个 `media` JSON（数字 → 真实文件名）。这里只做「解压到临时目录 + 只读查询」，
 * 不引入任何 Rust/JNI 依赖，也不碰用户手机上的 Anki 安装。
 *
 * 明确不支持的：`collection.anki21b`（Anki 2.1.50+ 的 zstd 压缩库）。zstd 解压需要额外原生库，
 * 与「不引入重依赖」的约束冲突，因此直接报可读错误而不是让用户拿到一个空题库。
 */
class ApkgArchive(private val apkg: File) : Closeable {

    data class RawNote(
        val id: Long,
        val mid: Long,
        val deckId: Long,
        val fields: List<String>,
        val tags: List<String>
    )

    val tempDir: File = File.createTempFile("anki", "").let { probe ->
        probe.delete()
        File(probe.absolutePath + "_dir").apply { mkdirs() }
    }

    private val zip: ZipFile by lazy {
        try {
            ZipFile(apkg)
        } catch (error: Exception) {
            throw AnkiException("不是有效的 Anki 卡组（压缩包损坏或不是 ZIP）：${error.message}")
        }
    }

    var deckName: String = "Anki 卡组"
        private set
    var fieldNames: List<String> = listOf("Front", "Back")
        private set
    var notes: List<RawNote> = emptyList()
        private set
    var skippedNotes: Int = 0
        private set
    var mediaMap: Map<String, String> = emptyMap()
        private set

    fun open(): ApkgArchive {
        // 损坏的包在任意一步都可能抛 SQLiteException / ZipException，
        // 统一收口成 AnkiException，界面与 MCP 才能给出可读提示而不是堆栈。
        try {
            val collectionEntry = pickCollectionEntry()
            val collectionFile = File(tempDir, "collection.db")
            extract(collectionEntry, collectionFile)
            mediaMap = readMediaMap()
            readNotes(collectionFile)
            return this
        } catch (error: AnkiException) {
            throw error
        } catch (error: Exception) {
            throw AnkiException("卡组解析失败：${error.message ?: error.javaClass.simpleName}")
        }
    }

    private fun pickCollectionEntry(): String {
        val names = zip.entries().toList().map { it.name }
        names.firstOrNull { it == "collection.anki2" || it == "collection.anki21" }?.let { return it }
        if (names.any { it == "collection.anki21b" }) {
            throw AnkiUnsupportedException(
                "该卡组使用 zstd 压缩（collection.anki21b，Anki 2.1.50+ 默认格式）。" +
                    "请在 Anki 桌面端「导出 → 支持旧版 Anki」重新导出为 .apkg 后再导入。"
            )
        }
        throw AnkiException("不是有效的 Anki 卡组：压缩包里没有 collection.anki2。")
    }

    private fun extract(entryName: String, destination: File) {
        val entry = zip.getEntry(entryName) ?: throw AnkiException("卡组缺少 $entryName。")
        zip.getInputStream(entry).use { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        }
    }

    private fun readMediaMap(): Map<String, String> {
        val entry = zip.getEntry("media") ?: return emptyMap()
        val raw = zip.getInputStream(entry).use { it.readBytes() }
        if (raw.isEmpty()) return emptyMap()
        return runCatching {
            val json = JSONObject(String(raw, Charsets.UTF_8))
            buildMap {
                json.keys().forEach { key ->
                    val name = json.optString(key).trim()
                    if (name.isNotBlank()) put(key, name)
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun readNotes(collectionFile: File) {
        val db = SQLiteDatabase.openDatabase(collectionFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            if (!db.hasTable("notes")) throw AnkiException("卡组数据库结构异常：缺少 notes 表。")
            val modelsJson = readColJson(db, "models")
            val decksJson = readColJson(db, "decks")
            val firstDeck = firstDeckName(decksJson)
            if (firstDeck != null) deckName = firstDeck

            val rows = mutableListOf<RawNote>()
            var skipped = 0
            db.rawQuery(
                "SELECT n.id, n.mid, n.flds, n.tags, c.did FROM notes n LEFT JOIN cards c ON c.nid = n.id ORDER BY n.id",
                null
            ).use { cursor ->
                val seen = hashSetOf<Long>()
                while (cursor.moveToNext() && rows.size < MAX_NOTES) {
                    val id = cursor.getLong(0)
                    if (!seen.add(id)) continue // 同一笔记多张卡时只取第一张
                    val mid = cursor.getLong(1)
                    val flds = cursor.getString(2).orEmpty()
                    val tags = cursor.getString(3).orEmpty()
                        .split(' ').map { it.trim() }.filter { it.isNotBlank() }
                    val deckId = if (cursor.isNull(4)) 1L else cursor.getLong(4)
                    val fields = flds.split(FIELD_SEPARATOR)
                    if (fields.all { it.isBlank() }) {
                        skipped++
                        continue
                    }
                    rows += RawNote(id = id, mid = mid, deckId = deckId, fields = fields, tags = tags)
                }
            }
            if (rows.isEmpty() && skipped == 0) throw AnkiException("卡组里没有任何笔记。")
            notes = rows
            skippedNotes = skipped
            fieldNames = fieldNamesOf(modelsJson, rows.firstOrNull()?.mid)
            rows.firstOrNull()?.deckId?.let { did ->
                deckNameOf(decksJson, did)?.let { deckName = it }
            }
        } finally {
            db.close()
        }
    }

    private fun readColJson(db: SQLiteDatabase, column: String): JSONObject? {
        return runCatching {
            db.rawQuery("SELECT $column FROM col LIMIT 1", null).use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val raw = cursor.getString(0).orEmpty()
                if (raw.isBlank()) null else JSONObject(raw)
            }
        }.getOrNull()
    }

    private fun fieldNamesOf(models: JSONObject?, mid: Long?): List<String> {
        val model = models?.optJSONObject(mid?.toString().orEmpty())
            ?: models?.let { m -> m.keys().asSequence().mapNotNull { m.optJSONObject(it) }.firstOrNull() }
            ?: return listOf("Front", "Back")
        val flds = model.optJSONArray("flds") ?: return listOf("Front", "Back")
        val names = (0 until flds.length()).mapNotNull { index ->
            flds.optJSONObject(index)?.optString("name")?.takeIf { it.isNotBlank() }
        }
        return names.ifEmpty { listOf("Front", "Back") }
    }

    private fun firstDeckName(decks: JSONObject?): String? {
        val keys = decks?.keys()?.asSequence()?.toList() ?: return null
        return keys.firstOrNull()?.let { deckNameOf(decks, it.toLongOrNull() ?: 1L) }
    }

    private fun deckNameOf(decks: JSONObject?, did: Long): String? {
        val deck = decks?.optJSONObject(did.toString()) ?: return null
        return deck.optString("name").takeIf { it.isNotBlank() }?.replace("::", " · ")
    }

    /** 按真实文件名读取媒体；名字被清洗且不允许路径穿越。 */
    fun extractMedia(entryKey: String, destination: File): File? {
        val realName = mediaMap[entryKey] ?: return null
        val safeName = AnkiMediaNames.sanitize(realName) ?: return null
        val entry = zip.getEntry(entryKey) ?: return null
        val target = File(destination, safeName)
        if (target.length() > MAX_MEDIA_BYTES) return null
        destination.mkdirs()
        zip.getInputStream(entry).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        if (target.length() > MAX_MEDIA_BYTES) {
            target.delete()
            return null
        }
        return target
    }

    override fun close() {
        runCatching { zip.close() }
        runCatching { tempDir.deleteRecursively() }
    }

    private fun SQLiteDatabase.hasTable(name: String): Boolean = runCatching {
        rawQuery("SELECT name FROM sqlite_master WHERE type='table' AND name='$name'", null).use { it.moveToFirst() }
    }.getOrDefault(false)

    companion object {
        private const val FIELD_SEPARATOR = "\u001f"
        private const val MAX_NOTES = 5_000
        private const val MAX_MEDIA_BYTES = 40L * 1024L * 1024L
    }
}

/** 媒体文件名清洗：只保留安全字符，任何路径成分一律剥掉。 */
object AnkiMediaNames {
    private val ILLEGAL = Regex("[\\\\/:*?\"<>|\\u0000]")

    fun sanitize(rawName: String): String? {
        val name = rawName.substringAfterLast('/').substringAfterLast('\\')
        val clean = name.replace(ILLEGAL, "_").trim()
        if (clean.isBlank() || clean == "." || clean == "..") return null
        if (clean.startsWith(".")) return null
        return clean.take(120)
    }
}
