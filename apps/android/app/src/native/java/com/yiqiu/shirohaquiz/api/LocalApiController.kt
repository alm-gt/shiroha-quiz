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

    @Synchronized
    fun start(context: Context): Boolean {
        val app = context.applicationContext
        if (isRunning()) return true
        stop()
        val token = LocalApiSettings.token(app)
        val candidate = LocalApiServer(
            context = app,
            token = token,
            port = LocalApiSettings.DEFAULT_PORT,
            allowAnonymous = LocalApiSettings.allowAnonymous(app)
        )
        return try {
            candidate.start(NanoHttpdTimeout.SOCKET_READ_TIMEOUT, true)
            server = candidate
            lastError = null
            Log.i(TAG, "Local API 已启动，端口 ${LocalApiSettings.DEFAULT_PORT}")
            true
        } catch (error: Throwable) {
            lastError = error.message ?: error::class.simpleName
            Log.w(TAG, "Local API 启动失败：$lastError")
            runCatching { candidate.stop() }
            false
        }
    }

    @Synchronized
    fun stop() {
        server?.let { runCatching { it.stop() } }
        server = null
    }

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
        "http://${lanIp() ?: "127.0.0.1"}:${LocalApiSettings.DEFAULT_PORT}"
}

/** NanoHTTPD 的读超时（毫秒）。 */
private object NanoHttpdTimeout {
    const val SOCKET_READ_TIMEOUT = 10_000
}