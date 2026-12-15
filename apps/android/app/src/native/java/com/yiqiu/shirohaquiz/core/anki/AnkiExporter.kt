package com.yiqiu.shirohaquiz.core.anki

import android.database.sqlite.SQLiteDatabase
import com.yiqiu.shirohaquiz.state.QuizBank
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Shiroha 题库 → 标准 `.apkg`（Round 12）。
 *
 * 写的是 Anki 的**旧版 schema（ver=11，collection.anki2）**：这一版不需要 zstd、不需要
 * 新版 metadata 文件，桌面端 Anki 直接能打开——也正好是我们自己读得回来的格式，
 * 于是「导出 → 再导入」的往返可以单测验证，而不是只能人工点一遍。
 *
 * 卡组结构固定为单模型双字段：
 * - Front = 题干
 * - Back = 解析（没有解析时退回答案）
 */
object AnkiExporter {

    private const val MODEL_ID = 1L
    private const val DECK_ID = 1L
    private const val FIELD_SEPARATOR = "\u001f"
    private const val MAX_MEDIA_FILES = 500

    private val IMG_REF = Regex("!\\[[^\\]]*\\]\\((file://)?([^)]+)\\)")

    fun export(
        bank: QuizBank,
        output: File,
        deckName: String = bank.name,
        includeMedia: Boolean = true
    ): AnkiExportResult {
        if (bank.questions.isEmpty()) throw AnkiException("题库为空，无法导出 Anki 卡组。")
        val workDir = File.createTempFile("anki_export", "").let { probe ->
            probe.delete()
            File(probe.absolutePath + "_dir").apply { mkdirs() }
        }
        val collectionFile = File(workDir, "collection.anki2")
        val mediaFiles = linkedMapOf<String, File>() // zip 内数字名 → 源文件
        val mediaNames = linkedMapOf<String, String>() // 数字名 → 真实文件名
        val rows = mutableListOf<Triple<Long, String, String>>() // id, front, back

        try {
            var noteId = 1L
            bank.questions.forEach { question ->
                val sources = mutableListOf<Pair<String, String>>() // 原路径 → zip 内名
                fun resolve(path: String): String? {
                    val file = File(path)
                    if (!includeMedia || !file.isFile) return null
                    sources.firstOrNull { it.first == file.absolutePath }?.let { return it.second }
                    if (mediaFiles.size >= MAX_MEDIA_FILES) return null
                    val safe = AnkiMediaNames.sanitize(file.name) ?: "media.bin"
                    val key = mediaFiles.size.toString()
                    val unique = if (mediaNames.values.contains(safe)) "${mediaFiles.size}_$safe" else safe
                    mediaFiles[key] = file
                    mediaNames[key] = unique
                    sources += file.absolutePath to unique
                    return unique
                }

                val front = AnkiHtml.toAnkiHtml(question.question, ::resolve)
                val backSource = question.analysis.takeIf { it.isNotBlank() }
                    ?: question.answer.joinToString("\n")
                val back = AnkiHtml.toAnkiHtml(backSource, ::resolve)
                rows += Triple(noteId, front, back)
                noteId++
            }

            writeCollection(collectionFile, deckName, rows)
            writeZip(output, collectionFile, mediaFiles, mediaNames)
            return AnkiExportResult(
                file = output,
                questionCount = rows.size,
                mediaCount = mediaFiles.size
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun writeCollection(collectionFile: File, deckName: String, rows: List<Triple<Long, String, String>>) {
        val db = SQLiteDatabase.openOrCreateDatabase(collectionFile, null)
        try {
            db.execSQL(
                """
                CREATE TABLE col (
                    id integer primary key, crt integer, mod integer, scm integer, ver integer,
                    dty integer, usn integer, ls integer, conf text, models text, decks text,
                    dconf text, tags text
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE notes (
                    id integer primary key, guid text, mid integer, mod integer, usn integer,
                    tags text, flds text, sfld integer, csum integer, flags integer, data text
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE cards (
                    id integer primary key, nid integer, did integer, ord integer, mod integer,
                    usn integer, type integer, queue integer, due integer, ivl integer, factor integer,
                    reps integer, lapses integer, left integer, odue integer, odid integer,
                    flags integer, data text
                )
                """.trimIndent()
            )
            db.execSQL("CREATE TABLE revlog (id integer primary key, cid integer, usn integer, ease integer, ivl integer, lastIvl integer, factor integer, time integer, type integer)")
            db.execSQL("CREATE TABLE graves (usn integer, oid integer, type integer)")

            val now = System.currentTimeMillis()
            val models = JSONObject().put(
                MODEL_ID.toString(),
                JSONObject()
                    .put("id", MODEL_ID)
                    .put("name", "Shiroha Basic")
                    .put("type", 0)
                    .put("mod", now / 1000)
                    .put("usn", 0)
                    .put("sortf", 0)
                    .put("did", DECK_ID)
                    .put("tags", JSONArray())
                    .put("flds", JSONArray().apply {
                        put(JSONObject().put("name", "Front").put("ord", 0).put("sticky", false).put("rtl", false).put("font", "Arial").put("size", 20))
                        put(JSONObject().put("name", "Back").put("ord", 1).put("sticky", false).put("rtl", false).put("font", "Arial").put("size", 20))
                    })
                    .put("tmpls", JSONArray().put(
                        JSONObject()
                            .put("name", "Card 1")
                            .put("ord", 0)
                            .put("qfmt", "{{Front}}")
                            .put("afmt", "{{FrontSide}}<hr id=answer>{{Back}}")
                    ))
                    .put("css", ".card { font-family: arial; font-size: 20px; text-align: left; }")
                    .put("latexPre", "\\documentclass[12pt]{article}\\special{papersize=3in,5in}\\usepackage[utf8]{inputenc}\\usepackage{amssymb,amsmath}\\pagestyle{empty}\\setlength{\\parindent}{0in}\\begin{document}")
                    .put("latexPost", "\\end{document}")
                    .put("req", JSONArray().put(JSONArray().put(0).put("any")))
            )
            val decks = JSONObject().put(
                DECK_ID.toString(),
                JSONObject()
                    .put("id", DECK_ID)
                    .put("name", deckName.ifBlank { "Shiroha Quiz" })
                    .put("desc", "")
                    .put("mod", now / 1000)
                    .put("usn", 0)
                    .put("collapsed", false)
                    .put("browserCollapsed", false)
                    .put("conf", 1)
                    .put("dyn", 0)
                    .put("extendNew", 10)
                    .put("extendRev", 50)
            )
            db.execSQL(
                "INSERT INTO col (id, crt, mod, scm, ver, dty, usn, ls, conf, models, decks, dconf, tags) " +
                    "VALUES (1, ?, ?, ?, 11, 0, 0, 0, '{}', ?, ?, '{}', '{}')",
                arrayOf<Any>(now / 1000, now / 1000, now / 1000, models.toString(), decks.toString())
            )

            rows.forEachIndexed { index, (id, front, back) ->
                val flds = "$front$FIELD_SEPARATOR$back"
                val sfld = AnkiHtml.plainText(front).take(512)
                db.execSQL(
                    "INSERT INTO notes (id, guid, mid, mod, usn, tags, flds, sfld, csum, flags, data) " +
                        "VALUES (?, ?, ?, ?, 0, '', ?, ?, ?, 0, '')",
                    arrayOf<Any>(
                        id, guidFor(id), MODEL_ID, now / 1000, flds, sfld, checksumOf(sfld)
                    )
                )
                db.execSQL(
                    "INSERT INTO cards (id, nid, did, ord, mod, usn, type, queue, due, ivl, factor, reps, lapses, left, odue, odid, flags, data) " +
                        "VALUES (?, ?, ?, 0, ?, 0, 0, 0, ?, 0, 2500, 0, 0, 0, 0, 0, 0, '')",
                    arrayOf<Any>(id, id, DECK_ID, now / 1000, index + 1)
                )
            }
        } finally {
            db.close()
        }
    }

    private fun writeZip(
        output: File,
        collectionFile: File,
        mediaFiles: Map<String, File>,
        mediaNames: Map<String, String>
    ) {
        output.parentFile?.mkdirs()
        ZipOutputStream(output.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("collection.anki2"))
            collectionFile.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()

            mediaFiles.forEach { (key, file) ->
                zip.putNextEntry(ZipEntry(key))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }

            // Anki 约定：media 映射表必须最后写入（它在读取时要跳过尚未出现的条目）
            zip.putNextEntry(ZipEntry("media"))
            val mediaJson = JSONObject()
            mediaNames.forEach { (key, name) -> mediaJson.put(key, name) }
            zip.write(mediaJson.toString().toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }

    private fun guidFor(id: Long): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(id.toString().toByteArray())
        val builder = StringBuilder()
        digest.take(10).forEach { builder.append(CHAR_SET[(it.toInt() and 0xFF) % CHAR_SET.length]) }
        return builder.toString()
    }

    private fun checksumOf(text: String): Long {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        val head = digest.take(4).joinToString("") { String.format("%02x", it) }
        return head.toLongOrNull(16) ?: 0L
    }

    private const val CHAR_SET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
}
