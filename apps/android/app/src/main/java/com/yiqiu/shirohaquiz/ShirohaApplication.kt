package com.yiqiu.shirohaquiz

import android.app.Application
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.logging.CrashHandler

/**
 * 进程入口（Round 12.1 新增）。
 *
 * 只做两件事：初始化日志目录、装上崩溃黑匣子。其余初始化仍留在 `MainActivity`，
 * 因为它们的时序与首屏启动动画耦合，挪到 Application 只会拉长冷启动白屏时间。
 *
 * 放在 `main` 源集而不是 `native`，是为了让 web flavor 也能编译通过（manifest 只有一份）。
 */
class ShirohaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        CrashHandler.install(this)
        AppLog.i("App", "进程启动 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    }
}
