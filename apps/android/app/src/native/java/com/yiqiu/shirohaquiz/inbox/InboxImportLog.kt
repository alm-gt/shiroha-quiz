package com.yiqiu.shirohaquiz.inbox

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 后台导入日志：给用户一个「为什么我的文件没进来」的抓手。
 *
 * 存在 SharedPreferences 里（最多 50 条，新的在前），不写 Room——
 * 日志是诊断信息，不该进备份、也不该参与同步。
 */
object InboxImportLog {

    private const val PREFS = "shiroha_inbox"
    private const val KEY_LOG = "import_log"
    private const val MAX_ENTRIES = 50

    data class Entry(
        val at: Long,
        val ok: Boolean,
        val fileName: String,
        val message: String
    ) {
        fun format(): String {
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(at))
            return "[$time] ${if (ok) "成功" else "失败"}: $fileName - $message"
        }
    }

    fun entries(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LOG, null)
            ?.takeIf { it.isNotBlank() }
            ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        Entry(
                            at = item.optLong("at", 0L),
                            ok = item.optBoolean("ok", false),
                            fileName = item.optString("fileName"),
                            message = item.optString("message")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun record(context: Context, ok: Boolean, fileName: String, message: String, now: Long = System.currentTimeMillis()) {
        val updated = (listOf(Entry(now, ok, fileName, message)) + entries(context)).take(MAX_ENTRIES)
        val array = JSONArray()
        updated.forEach { entry ->
            array.put(
                JSONObject()
                    .put("at", entry.at)
                    .put("ok", entry.ok)
                    .put("fileName", entry.fileName)
                    .put("message", entry.message)
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LOG, array.toString())
            .apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_LOG).apply()
    }
}