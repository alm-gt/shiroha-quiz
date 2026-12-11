package com.yiqiu.shirohaquiz.plugins

import android.content.Context
import org.json.JSONObject

/**
 * 插件启用状态（按文件名持久化，默认启用）。
 *
 * 用文件名而不是完整路径做 key：工作区换目录、插件从 assets 换到工作区时，
 * 用户的开关选择仍然有效。文件内容更新不影响状态。
 */
internal object PluginSettings {

    private const val PREFS = "shiroha_plugins"
    private const val KEY_STATES = "enabled_states"

    fun isEnabled(context: Context, name: String): Boolean = states(context)[name] ?: true

    fun setEnabled(context: Context, name: String, enabled: Boolean) {
        val map = states(context).toMutableMap()
        map[name] = enabled
        val json = JSONObject()
        map.forEach { (key, value) -> json.put(key, value) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATES, json.toString())
            .apply()
    }

    fun states(context: Context): Map<String, Boolean> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STATES, null)
            ?.takeIf { it.isNotBlank() }
            ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                json.keys().forEach { key ->
                    put(key, json.optBoolean(key, true))
                }
            }
        }.getOrDefault(emptyMap())
    }

    /** 清掉已经不存在的插件的状态，避免 prefs 无限增长。 */
    fun prune(context: Context, existing: Set<String>) {
        val current = states(context)
        val kept = current.filterKeys { it in existing }
        if (kept.size == current.size) return
        val json = JSONObject()
        kept.forEach { (key, value) -> json.put(key, value) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATES, json.toString())
            .apply()
    }
}