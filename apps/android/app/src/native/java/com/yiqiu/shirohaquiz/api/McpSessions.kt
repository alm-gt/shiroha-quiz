package com.yiqiu.shirohaquiz.api

import java.io.InputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * 一条 SSE 连接的输出流。
 *
 * NanoHTTPD 2.3.1 的 `Response` 在 chunked 模式下是**逐次 write 直接发 chunk**（内部没有缓冲），
 * 所以这里把「一次 SSE 事件」当成一次 `read()` 返回值，客户端就能立刻收到，不会被攒包。
 *
 * 写侧用无界队列（事件量很小）；读侧阻塞等待，超时就吐一行 SSE 注释当心跳——
 * 既能让中间的 NAT / 代理不掐连接，也能借此发现客户端已经断开（写入抛 IOException → close）。
 */
class SseStream(
    private val keepAliveMillis: Long = 15_000L,
    private val onClosed: () -> Unit = {}
) : InputStream() {

    private val queue = LinkedBlockingQueue<ByteArray>()

    @Volatile
    private var closed = false
    private var pending: ByteArray? = null
    private var pendingOffset = 0

    val isClosed: Boolean get() = closed

    fun send(event: String?, data: String) {
        if (closed) return
        val builder = StringBuilder(64 + data.length)
        if (event != null) builder.append("event: ").append(event).append('\n')
        data.split('\n').forEach { line -> builder.append("data: ").append(line).append('\n') }
        builder.append('\n')
        queue.offer(builder.toString().toByteArray(Charsets.UTF_8))
    }

    override fun read(): Int {
        val single = ByteArray(1)
        val count = read(single, 0, 1)
        return if (count <= 0) -1 else single[0].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (true) {
            val current = pending
            if (current != null) {
                val remaining = current.size - pendingOffset
                if (remaining > 0) {
                    val count = minOf(remaining, len)
                    System.arraycopy(current, pendingOffset, b, off, count)
                    pendingOffset += count
                    if (pendingOffset >= current.size) {
                        pending = null
                        pendingOffset = 0
                    }
                    return count
                }
                pending = null
                pendingOffset = 0
            }
            if (closed) return -1

            val item = queue.poll(keepAliveMillis, TimeUnit.MILLISECONDS)
            if (item == null) {
                if (closed) return -1
                val keepAlive = ": keep-alive\n\n".toByteArray(Charsets.UTF_8)
                val count = minOf(keepAlive.size, len)
                System.arraycopy(keepAlive, 0, b, off, count)
                if (count < keepAlive.size) {
                    pending = keepAlive
                    pendingOffset = count
                }
                return count
            }
            if (item.isEmpty()) {
                closed = true
                return -1
            }
            pending = item
            pendingOffset = 0
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        queue.offer(ByteArray(0))
        onClosed()
    }
}

/**
 * MCP SSE 会话表。
 *
 * 每个 `GET /mcp` 建一个 session，`POST /mcp/message?sessionId=` 靠它找回推流通道。
 * 空闲会话由 [reapIdle] 清理（默认 30 分钟）——客户端崩了不会发 close，必须靠超时兜底。
 */
object McpSessions {

    const val IDLE_TIMEOUT_MILLIS = 30 * 60 * 1000L

    class Session(
        val id: String,
        val stream: SseStream,
        val createdAt: Long = System.currentTimeMillis()
    ) {
        @Volatile
        var lastActiveAt: Long = System.currentTimeMillis()

        fun touch() {
            lastActiveAt = System.currentTimeMillis()
        }
    }

    private val sessions = ConcurrentHashMap<String, Session>()

    fun create(): Session {
        val id = UUID.randomUUID().toString().replace("-", "")
        lateinit var session: Session
        val stream = SseStream(onClosed = { sessions.remove(id) })
        session = Session(id = id, stream = stream)
        sessions[id] = session
        return session
    }

    fun get(sessionId: String?): Session? {
        val session = sessions[sessionId] ?: return null
        session.touch()
        return session
    }

    fun remove(sessionId: String) {
        sessions.remove(sessionId)?.stream?.close()
    }

    fun clear() {
        sessions.keys.toList().forEach { remove(it) }
    }

    fun activeCount(): Int = sessions.size

    fun reapIdle(now: Long = System.currentTimeMillis()): Int {
        val expired = sessions.values.filter { now - it.lastActiveAt > IDLE_TIMEOUT_MILLIS }
        expired.forEach { remove(it.id) }
        return expired.size
    }
}