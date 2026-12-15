// Round 12.2：导入页的进程级守护。
//
// 为什么不用 try/catch：Compose 编译器明确禁止把可组合函数调用包在 try/catch 里
// （"Try catch is not supported around composable function invocations"）。而 VerifyError
// 恰恰是在组合过程中首次调用 ImportScreen 时才抛出的，属于进程级致命错误——即使能捕获，
// 该次组合的 slot table 也已经不一致。因此这里改成「打开中」标记 + 下次启动回收：
//
// 1. 进入导入页前写入 flag；
// 2. 导入页组合成功后（LaunchedEffect）清掉 flag；
// 3. 若下次启动时 flag 仍在，说明上一进程死在导入页 —— 提示用户并保留日志，不再自动进入该页。
package com.yiqiu.shirohaquiz.ui.app

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.yiqiu.shirohaquiz.core.logging.AppLog

internal object ImportCrashGuard {

    private const val PREFS = "import_open_guard"
    private const val KEY_OPENING = "opening"
    private const val KEY_FAILURES = "consecutive_failures"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 进入导入页之前调用。 */
    fun markOpening(context: Context) {
        prefs(context).edit().putBoolean(KEY_OPENING, true).apply()
    }

    /** 导入页组合成功之后调用。 */
    fun markOpened(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_OPENING, false)
            .putInt(KEY_FAILURES, 0)
            .apply()
    }

    /**
     * 启动时调用：上一进程若死在导入页则返回 true（并清掉标记，避免每次启动都提示）。
     */
    fun consumeCrashNotice(context: Context): Boolean {
        val store = prefs(context)
        if (!store.getBoolean(KEY_OPENING, false)) return false
        val failures = store.getInt(KEY_FAILURES, 0) + 1
        store.edit().putBoolean(KEY_OPENING, false).putInt(KEY_FAILURES, failures).apply()
        AppLog.e(
            "Nav",
            "上次打开「导入题库」时进程异常退出（连续第 " + failures + " 次），已阻止自动回到该页；" +
                "详见 filesDir/logs/ 下的 app-*.log"
        )
        return true
    }

    /** 仅供测试与自诊断：当前连续失败次数。 */
    fun failureCount(context: Context): Int = prefs(context).getInt(KEY_FAILURES, 0)

    fun resetForTesting(context: Context) {
        prefs(context).edit().clear().apply()
    }
}

/** 启动时的一声提示：上次打开导入页崩过。 */
@Composable
internal fun ImportCrashNoticeHost() {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        visible = ImportCrashGuard.consumeCrashNotice(context)
    }
    if (visible) {
        AlertDialog(
            onDismissRequest = { visible = false },
            title = { Text("导入页上次异常退出") },
            text = {
                Text(
                    "上一次打开「导入题库」时进程异常退出，原因已写入运行日志" +
                        "（我的 → 运行日志 可查看、导出）。现在已回到首页，导入页需要你再次点击进入。"
                )
            },
            confirmButton = {
                TextButton(onClick = { visible = false }) { Text("知道了") }
            }
        )
    }
}
