package com.yiqiu.shirohaquiz

import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.logging.CrashHandler
import com.yiqiu.shirohaquiz.core.logging.LogWriter
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Round 12.3：日志与崩溃捕获必须在 attachBaseContext 阶段就装好。
 *
 * 之前只在 `onCreate` 里装，ContentProvider / 静态初始化块先崩的话日志目录是空的。
 * 这里用 [ShirohaApplication] 作为 Robolectric 的 Application，不做任何手工初始化，
 * 直接断言「崩溃处理器已安装」「日志目录已绑定」「写盘线程已起来」。
 *
 * 不在这里断言写盘内容：Robolectric 的 dataDir 在 Application attach 之后才最终确定，
 * attach 时绑定到的路径与测试线程随后看到的 `filesDir` 可能不是同一个；写盘断言放在
 * 显式 init 的 `AppLogFlushTest` 里，更贴近真实且不依赖 Robolectric 的内部时序。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = ShirohaApplication::class)
class ShirohaApplicationLoggingTest {

    @Test
    fun crashHandlerInstalledWithoutExplicitInit() {
        assertTrue("CrashHandler 应在 attachBaseContext 阶段就装上", CrashHandler.isInstalled())
    }

    @Test
    fun logDirectoryIsBoundDuringAttach() {
        assertTrue("AppLog 必须在 attachBaseContext 阶段就初始化成功", AppLog.isInitialized())
        val bound = LogWriter.dirOrNull()
        assertTrue("日志目录必须已绑定且存在：$bound", bound != null && bound.isDirectory)
        assertTrue("绑定目录应位于 filesDir 之下：$bound", bound!!.absolutePath.contains("files"))
    }

    @Test
    fun writeWorkerIsAliveAfterAttach() {
        assertTrue("写盘线程必须已经起来（否则日志只会堆在队列里）", LogWriter.isWorkerAlive())
    }
}
