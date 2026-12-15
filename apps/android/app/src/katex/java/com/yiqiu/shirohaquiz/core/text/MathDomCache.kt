package com.yiqiu.shirohaquiz.core.text

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import java.security.MessageDigest

/**
 * DOM 渲染结果缓存（Round 9）。
 *
 * 动机：离屏预渲染只解决了「WebView 创建 + 页面加载」，KaTeX 对每段文本的
 * `katex.render` 仍要重新做词法分析、宏展开与盒模型排版。把排版好的 `#root.innerHTML`
 * 存下来，冷启动直接写回 DOM，就只剩一次布局计算。
 *
 * 三层结构：
 * - L1 内存 LRU（最多 [MAX_ENTRIES] 条，accessOrder），命中是纳秒级；
 * - L2 Room `rendered_html` 表，冷启动 [warm] 灌回 L1；
 * - 键 = 文本 SHA-256，文本一改哈希就变，天然失效，不需要手工清理。
 *
 * 线程约定：[get] 只读内存，可在主线程调用；[put] / [warm] 走 RoomStore 的后台单线程。
 */
internal object MathDomCache {

    const val MAX_ENTRIES = 300

    private val memory = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_ENTRIES
    }

    @Volatile
    private var warmed = false

    @Volatile
    var hits: Long = 0L
        private set

    @Volatile
    var misses: Long = 0L
        private set

    fun hashOf(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val builder = StringBuilder(digest.size * 2)
        digest.forEach { byte ->
            val value = byte.toInt() and 0xFF
            builder.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
        }
        return builder.toString()
    }

    /** 命中返回渲染好的 innerHTML；未命中（或已调 [clear]）返回 null。 */
    @Synchronized
    fun get(text: String): String? {
        if (text.isBlank()) return null
        val cached = memory[hashOf(text)]
        if (cached != null) hits++ else misses++
        return cached
    }

    /** 只查 L1，不计数（给预取判断「要不要顺带回传 DOM」用）。 */
    @Synchronized
    fun isCached(text: String): Boolean = text.isNotBlank() && memory.containsKey(hashOf(text))

    /** 写 L1 + 异步落 L2。空串不缓存，避免把渲染失败固化下来。 */
    fun put(context: Context?, text: String, html: String) {
        if (context == null || text.isBlank() || html.isBlank()) return
        val key = hashOf(text)
        synchronized(this) { memory[key] = html }
        RoomStore.saveRenderedHtml(key, html)
    }

    /** 冷启动预热：把最近落库的条目灌进 L1。只做一次，重复调用无副作用。 */
    fun warm(context: Context?) {
        if (context == null || warmed) return
        if (!RoomStore.isReady()) return
        warmed = true
        // Round 12：冷启动顺带治理 L2 容量，避免长期使用后表无限膨胀。
        RoomStore.enforceRenderedHtmlLimit()
        val rows = RoomStore.recentRenderedHtml(MAX_ENTRIES)
        if (rows.isEmpty()) return
        synchronized(this) {
            rows.forEach { memory[it.textHash] = it.html }
        }
    }

    /** 清空两层缓存（「重建渲染缓存」入口）。 */
    @Synchronized
    fun clear() {
        memory.clear()
        hits = 0L
        misses = 0L
    }

    /**
     * 精确失效一条：题干/解析被改写后调用。
     *
     * 缓存键是文本哈希，理论上文本一改就自然 miss；但旧条目会一直占着 L2 空间，
     * 而且真机上的「同一段文本被改回原样」会让旧排版复活，所以写操作要显式删掉。
     */
    fun invalidate(context: Context?, text: String) {
        if (context == null || text.isBlank()) return
        val key = hashOf(text)
        synchronized(this) { memory.remove(key) }
        RoomStore.deleteRenderedHtml(key)
    }

    fun invalidateAll(context: Context?) {
        clear()
        warmed = false
        if (context != null) RoomStore.clearRenderedHtml()
    }

    @Synchronized
    fun size(): Int = memory.size

    /** 命中率，仅用于交付报告的观测指标。 */
    fun hitRate(): Double {
        val total = hits + misses
        return if (total == 0L) 0.0 else hits.toDouble() / total.toDouble()
    }

    private val HEX = "0123456789abcdef".toCharArray()
}
