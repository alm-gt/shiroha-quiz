package com.yiqiu.shirohaquiz.core.logging

import android.content.Context
import android.os.Build
import com.yiqiu.shirohaquiz.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 崩溃黑匣子（Round 12.1）。
 *
 * 未捕获异常发生时进程即将被杀，任何异步写盘都可能写不完，所以这里：
 * 1. **同步**把报告写进当天日志文件；
 * 2. 再把同一份报告落到 `last-crash.txt`，供下次启动在设置页提示；
 * 3. 最后原样交还给系统默认处理器（保留系统崩溃弹窗 / Play 上报行为）。
 *
 * 报告里只放机型、版本、线程、堆栈——**不放任何用户数据**，凭据由 [LogRedaction] 兜底。
 */
object CrashHandler {

    private val stampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val handlerLock = Any()

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        val appContext = context.applicationContext
        synchronized(handlerLock) {
            if (installed) return
            installed = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching { recordCrash(appContext, thread, throwable) }
                previous?.uncaughtException(thread, throwable)
            }
        }
    }

    fun isInstalled(): Boolean = installed

    internal fun recordCrash(context: Context, thread: Thread?, throwable: Throwable, at: Long = System.currentTimeMillis()) {
        val report = formatReport(thread, throwable, at)
        // 崩溃日志直接同步写，绕过队列
        LogWriter.appendCrashBlock(report)
        AppLog.writeLastCrash(context, report)
    }

    internal fun formatReport(thread: Thread?, throwable: Throwable, at: Long = System.currentTimeMillis()): String {
        val header = buildString {
            append(stampFormat.format(Date(at)))
            append(" E/Crash: 未捕获异常，进程即将退出")
        }
        val device = buildString {
            append("    设备：").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
            append(" / Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(')')
            append("    App ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(')')
            append("    线程：").append(thread?.name ?: "unknown").append(" [").append(thread?.id ?: -1L).append(']')
        }
        val stack = LogRedaction.redact(throwable.stackTraceToString())
            .lineSequence()
            .joinToString("\n") { "    $it" }
        return "$header\n$device\n$stack\n"
    }
}
