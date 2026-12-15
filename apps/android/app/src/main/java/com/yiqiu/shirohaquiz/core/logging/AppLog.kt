package com.yiqiu.shirohaquiz.core.logging

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LogLevel(val code: String, val rank: Int) {
    VERBOSE("V", 0),
    DEBUG("D", 1),
    INFO("I", 2),
    WARN("W", 3),
    ERROR("E", 4);

    companion object {
        fun of(code: String): LogLevel? = entries.firstOrNull { it.code == code }

        /** MCP/UI 的 `level` 参数：ALL 返回全部，其它按「不低于该级别」筛选。 */
        fun parse(raw: String?): LogLevel? = when (raw?.trim()?.uppercase(Locale.US)) {
            null, "", "ALL", "V", "VERBOSE" -> null
            "D", "DEBUG" -> DEBUG
            "I", "INFO" -> INFO
            "W", "WARN", "WARNING" -> WARN
            "E", "ERROR" -> ERROR
            else -> null
        }
    }
}

data class LogEntry(
    val time: String,
    val level: LogLevel,
    val tag: String,
    val message: String,
    /** 原始行（含紧随其后的堆栈续行），导出与复制时保留原样。 */
    val raw: String
)

/**
 * 应用日志门面（Round 12.1）。
 *
 * 一次调用同时做三件事：写 logcat、写本地文件、必要时补上异常堆栈。
 * **所有入口都先脱敏再落盘**，因此日志文件可以原样交给别人排查。
 */
object AppLog {

    private const val MAX_MESSAGE_CHARS = 4_000
    private const val LAST_CRASH_FILE = "last-crash.txt"
    private val stampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val lineStart = Regex("^(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3}) ([VDIWEF])/(.+?): (.*)$")

    @Volatile
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        // 只有真的把目录装好才算初始化成功：attachBaseContext 阶段若 filesDir 还不可用，
        // 这里不能把 initialized 置位，否则 onCreate 的兜底会被跳过，日志将永久为空。
        val ok = runCatching { LogWriter.init(context) }.isSuccess
        initialized = ok
    }

    /** 仅测试/诊断用：当前是否已成功绑定日志目录。 */
    fun isInitialized(): Boolean = initialized

    fun d(tag: String, message: String, throwable: Throwable? = null) =
        write(LogLevel.DEBUG, tag, message, throwable)

    fun i(tag: String, message: String, throwable: Throwable? = null) =
        write(LogLevel.INFO, tag, message, throwable)

    fun w(tag: String, message: String, throwable: Throwable? = null) =
        write(LogLevel.WARN, tag, message, throwable)

    fun e(tag: String, message: String, throwable: Throwable? = null) =
        write(LogLevel.ERROR, tag, message, throwable)

    /**
     * 强制把已排队的日志刷到磁盘（Round 12.3）。
     * 任务失败、即将退出、或用户要导出现场时调用；正常路径不必调用（队列线程自己会写）。
     */
    fun flush() = runCatching { LogWriter.flush() }.let { }

    private fun write(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val safeTag = LogRedaction.redact(tag).take(64)
        val safeMessage = LogRedaction.redact(message).take(MAX_MESSAGE_CHARS)
        runCatching {
            when (level) {
                LogLevel.VERBOSE -> Log.v(safeTag, safeMessage, throwable)
                LogLevel.DEBUG -> Log.d(safeTag, safeMessage, throwable)
                LogLevel.INFO -> Log.i(safeTag, safeMessage, throwable)
                LogLevel.WARN -> Log.w(safeTag, safeMessage, throwable)
                LogLevel.ERROR -> Log.e(safeTag, safeMessage, throwable)
            }
        }
        val builder = StringBuilder(buildString {
            append(stampFormat.format(Date()))
            append(' ').append(level.code).append('/').append(safeTag).append(": ").append(safeMessage)
        })
        if (throwable != null) {
            val stack = LogRedaction.redact(throwable.stackTraceToString())
            stack.lineSequence().forEach { line ->
                builder.append('\n').append("    ").append(line)
            }
        }
        LogWriter.append(builder.toString())
    }

    // ---------------------------------------------------------------- 读取

    /** 读最近日志条目（跨文件，旧 → 新），按级别与关键词过滤后取尾部 [limit] 条。 */
    fun entries(
        context: Context,
        level: LogLevel? = null,
        keyword: String? = null,
        limit: Int = 100
    ): List<LogEntry> {
        val all = allEntries(context)
        val needle = keyword?.trim()?.lowercase(Locale.US).orEmpty()
        return all.asSequence()
            .filter { entry ->
                level == null || entry.level.rank >= level.rank
            }
            .filter { entry ->
                needle.isEmpty() || entry.raw.lowercase(Locale.US).contains(needle)
            }
            .toList()
            .takeLast(limit.coerceAtLeast(1))
    }

    fun allEntries(context: Context): List<LogEntry> =
        LogWriter.filesIn(LogWriter.logDir(context)).flatMap { file ->
            runCatching { parseEntries(file.readText(Charsets.UTF_8)) }.getOrDefault(emptyList())
        }

    fun snapshotText(context: Context): String =
        allEntries(context).joinToString("\n") { it.raw }

    fun rawText(context: Context): String =
        LogWriter.filesIn(LogWriter.logDir(context)).joinToString("\n") {
            runCatching { it.readText(Charsets.UTF_8) }.getOrDefault("")
        }

    internal fun parseEntries(raw: String): List<LogEntry> {
        if (raw.isBlank()) return emptyList()
        val entries = mutableListOf<LogEntry>()
        var current: StringBuilder? = null
        var currentLevel = LogLevel.DEBUG
        var currentTime = ""
        var currentTag = ""
        var currentMessage = ""

        fun flush() {
            current?.let { body ->
                entries += LogEntry(currentTime, currentLevel, currentTag, currentMessage, body.toString())
            }
        }

        raw.lineSequence().forEach { line ->
            val match = lineStart.find(line)
            if (match != null) {
                flush()
                currentTime = match.groupValues[1]
                currentLevel = LogLevel.of(match.groupValues[2]) ?: LogLevel.DEBUG
                currentTag = match.groupValues[3]
                currentMessage = match.groupValues[4]
                current = StringBuilder(line)
            } else {
                current?.append('\n')?.append(line)
            }
        }
        flush()
        return entries
    }

    // ---------------------------------------------------------------- 崩溃

    fun lastCrash(context: Context): String? {
        val file = File(LogWriter.logDir(context), LAST_CRASH_FILE)
        if (!file.isFile) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun clearLastCrash(context: Context) {
        runCatching { File(LogWriter.logDir(context), LAST_CRASH_FILE).delete() }
    }

    internal fun writeLastCrash(context: Context, report: String) {
        val file = File(LogWriter.logDir(context), LAST_CRASH_FILE)
        runCatching { file.writeText(LogRedaction.redact(report), Charsets.UTF_8) }
    }

    // ---------------------------------------------------------------- 维护

    /** 清空全部日志文件（保留崩溃标记，由界面单独决定是否清）。 */
    fun clear(context: Context) {
        LogWriter.filesIn(LogWriter.logDir(context)).forEach { file ->
            runCatching { file.delete() }
        }
    }

    /**
     * 导出到工作区 `logs/shiroha-logs-{时间戳}.log`。
     * 返回给用户的一句话；失败时抛出可读异常，由调用方决定分享或提示。
     */
    fun exportToWorkspace(context: Context, fs: com.yiqiu.shirohaquiz.core.vault.WorkspaceFs, at: Long = System.currentTimeMillis()): String {
        val text = snapshotText(context)
        if (text.isBlank()) throw IllegalStateException("当前没有可导出的日志。")
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(at))
        val name = "shiroha-logs-$stamp.log"
        val path = "${LOG_DIR}/$name"
        if (!fs.write(path, text.toByteArray(Charsets.UTF_8))) {
            throw IllegalStateException("写入工作区失败：$path")
        }
        return path
    }

    const val LOG_DIR = "logs"
}
