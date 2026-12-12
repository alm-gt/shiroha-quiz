package com.yiqiu.shirohaquiz.api

import android.content.Context
import android.util.Log
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Local API 的生命周期：与设置开关保持一致，进程内单例。
 *
 * 启动失败（端口被占、权限不足）只记录状态，不让 App 崩——控制接口是附加能力，
 * 不能反过来影响刷题。
 */
object LocalApiController {

    private const val TAG = "LocalApi"

    @Volatile
    private var server: LocalApiServer? = null

    @Volatile
    var lastError: String? = null
        private set

    fun isRunning(): Boolean = server?.isAlive == true

    fun syncWithSettings(context: Context) {
        if (LocalApiSettings.enabled(context)) start(context) else stop()
    }

    /** UI 开关的一次切换结果：开关停在哪个状态、是否真的在跑、失败原因。 */
    data class ToggleResult(val enabled: Boolean, val running: Boolean, val error: String?)

    /**
     * 开关的统一入口。
     *
     * 关键约束：**打开失败必须回滚**。以前 UI 是先落盘再启动，启动失败也把开关留在"开"，
     * 用户看到"运行中"但端口其实是死的——这是本轮要修的核心体验问题。
     */
    fun toggle(context: Context, requested: Boolean): ToggleResult =
        toggleOn(context, requested, LocalApiSettings.DEFAULT_PORT)

    /** 指定端口版本，单测用它避开环境里可能被占用的 8080。 */
    internal fun toggleOn(context: Context, requested: Boolean, port: Int): ToggleResult {
        val app = context.applicationContext
        if (!requested) {
            LocalApiSettings.setEnabled(app, false)
            stop()
            return ToggleResult(enabled = false, running = false, error = null)
        }
        val ok = startOn(app, port)
        LocalApiSettings.setEnabled(app, ok)
        if (!ok) {
            return ToggleResult(enabled = false, running = false, error = lastError ?: "启动失败")
        }
        return ToggleResult(enabled = true, running = isRunning(), error = null)
    }

    fun start(context: Context): Boolean = startOn(context, LocalApiSettings.DEFAULT_PORT)

    /** 指定端口启动，供单测模拟"端口被占用"。 */
    internal fun startOn(context: Context, port: Int): Boolean {
        val app = context.applicationContext
        if (isRunning()) return true
        stop()
        val token = LocalApiSettings.token(app)
        val host = LocalApiSettings.bindHost(app)
        val candidate = LocalApiServer(
            context = app,
            token = token,
            port = port,
            allowAnonymous = LocalApiSettings.allowAnonymous(app),
            bindHost = host
        )
        Log.d(LocalApiServer.TAG, "starting Local API on $host:$port")
        return try {
            candidate.start(NanoHttpdTimeout.SOCKET_READ_TIMEOUT, true)
            server = candidate
            lastError = null
            Log.i(LocalApiServer.TAG, "Local API 已启动，绑定 $host:$port")
            true
        } catch (error: Throwable) {
            // 端口占用 / 权限不足：必须把原因留给 UI，并且不能留着半启动的实例
            lastError = when (error) {
                is java.net.BindException -> "端口 $port 已被占用"
                is java.io.IOException -> error.message ?: "网络绑定失败"
                else -> error.message ?: error::class.simpleName
            }
            Log.w(LocalApiServer.TAG, "Local API 启动失败：$lastError", error)
            runCatching { candidate.stop() }
            server = null
            false
        }
    }

    @Synchronized
    fun stop() {
        server?.let { runCatching { it.stop() } }
        server = null
    }

    /** 重启（改端口/绑定范围/令牌后调用）。 */
    @Synchronized
    fun restart(context: Context): Boolean {
        stop()
        return start(context)
    }

    /** UI 上展示的访问地址：仅本机模式给回环地址，否则给局域网 IP。 */
    fun displayHost(context: Context): String =
        if (LocalApiSettings.localOnly(context)) "127.0.0.1" else (lanIp() ?: "127.0.0.1")

    /** 局域网 IPv4 地址，给 MCP / 桌面端填 `SHIROHA_API_URL` 用。 */
    fun lanIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()
            ?.toList()
            .orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress }
            ?.hostAddress
    }.getOrNull()

    fun baseUrl(context: Context): String =
        "http://${displayHost(context)}:${LocalApiSettings.DEFAULT_PORT}"
}

/** NanoHTTPD 的读超时（毫秒）。 */
private object NanoHttpdTimeout {
    const val SOCKET_READ_TIMEOUT = 10_000
}