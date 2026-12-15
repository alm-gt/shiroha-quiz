package com.yiqiu.shirohaquiz

import android.app.Application
import android.content.Context
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.logging.CrashHandler

/**
 * 进程入口（Round 12.1 新增，Round 12.3 把初始化前移到 attachBaseContext）。
 *
 * 日志与崩溃黑匣子**必须在 attachBaseContext 里就装好**：ContentProvider、静态初始化块、
 * 多进程工具类都会在 `onCreate` 之前跑，一旦它们先崩，`onCreate` 里的初始化根本来不及执行，
 * 日志目录就永远是空的——这正是「出问题看不到原因」的另一半。两者都是幂等的。
 *
 * 其余初始化仍留在 `MainActivity`（时序与首屏启动动画耦合，挪走会拉长冷启动白屏）。
 * 放在 `main` 源集而不是 `native`，是为了让 web flavor 也能编译通过（manifest 只有一份）。
 */
class ShirohaApplication : Application() {

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        // 用 this 而不是 base：attachBaseContext 阶段 base 的 applicationContext 可能尚未就绪。
        // 内部全部 runCatching，这里不允许因为日志把进程搞挂；失败时 onCreate 会再试一次。
        AppLog.init(this)
        CrashHandler.install(this)
    }

    override fun onCreate() {
        super.onCreate()
        // 幂等兜底：attachBaseContext 万一没走到（某些测试/多进程入口），这里再装一次。
        AppLog.init(this)
        CrashHandler.install(this)
        AppLog.i("App", "进程启动 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    }
}
