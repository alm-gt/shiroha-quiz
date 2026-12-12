package com.yiqiu.shirohaquiz.api

import android.content.Context
import java.security.SecureRandom

/**
 * Local API 的开关与令牌。
 *
 * Token 是 32 位十六进制串，首次启用时自动生成并持久化；用户可以在设置页复制给
 * MCP Bridge / Claude Desktop。换设备或怀疑泄露时点「重置令牌」即可。
 */
object LocalApiSettings {

    const val DEFAULT_PORT = 8080
    private const val PREFS = "shiroha_local_api"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_TOKEN = "token"
    private const val KEY_ALLOW_ANONYMOUS = "allow_anonymous"
    private const val KEY_LOCAL_ONLY = "local_only"

    /** 监听全部网卡：手机连同一 Wi-Fi 的电脑 / MCP 客户端才能访问。 */
    const val BIND_ALL = "0.0.0.0"

    /** 只听回环：手机自身浏览器或 adb forward 可用，局域网其它设备连不上。 */
    const val BIND_LOOPBACK = "127.0.0.1"

    /**
     * 监听地址。
     *
     * NanoHTTPD 的 `NanoHTTPD(port)` 会走默认通配绑定，在少数 ROM / 双栈环境下
     * 表现为「只有 IPv6 通、IPv4 回环连不上」或反过来，所以这里显式传主机名。
     */
    fun bindHost(context: Context): String =
        if (localOnly(context)) BIND_LOOPBACK else BIND_ALL

    fun localOnly(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_LOCAL_ONLY, false)

    fun setLocalOnly(context: Context, localOnly: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_LOCAL_ONLY, localOnly)
            .apply()
    }

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
        if (enabled) token(context)
    }

    /**
     * 局域网免密：开启后同一 Wi-Fi 下任何设备无需令牌即可调用。
     * 默认关闭，且 UI 上必须配警告文案——这是把「App 的控制权」交给整个网段。
     */
    fun allowAnonymous(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ALLOW_ANONYMOUS, false)

    fun setAllowAnonymous(context: Context, allow: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALLOW_ANONYMOUS, allow)
            .apply()
    }

    fun token(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_TOKEN, null)?.takeIf { it.length >= 32 }?.let { return it }
        val generated = newToken()
        prefs.edit().putString(KEY_TOKEN, generated).apply()
        return generated
    }

    fun regenerateToken(context: Context): String {
        val generated = newToken()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TOKEN, generated)
            .apply()
        return generated
    }

    private fun newToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}