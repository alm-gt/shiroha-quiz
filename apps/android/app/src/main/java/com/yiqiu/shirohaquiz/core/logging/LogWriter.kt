package com.yiqiu.shirohaquiz.core.logging

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue

/**
 * 日志落盘（Round 12.1）。
 *
 * 三条硬约束：
 * 1. **独立单线程队列**：业务线程只做一次 `queue.offer`，写盘失败也不回抛——日志不该让主流程变慢或崩溃。
 * 2. **单文件 ≤ 2 MB**：同一天超过 2 MB 滚动到 `app-YYYY-MM-DD-2.log`，避免单个文件无限长大。
 * 3. **最多 7 天、总量 ≤ 10 MB**：写盘前按文件日期与总大小清理，旧日志自动消失。
 *
 * 崩溃走 [appendCrashBlock]：队列线程可能已经死了，所以直接同步追加。
 */
object LogWriter {

    const val DIR_NAME = "logs"
    const val MAX_FILE_BYTES = 2L * 1024 * 1024
    const val MAX_TOTAL_BYTES = 10L * 1024 * 1024
    const val RETENTION_DAYS = 7L
    private const val QUEUE_CAPACITY = 4096
    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    private val queue = LinkedBlockingQueue<String>(QUEUE_CAPACITY)
    private val fileLock = Any()
    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val stampFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var dir: File? = null

    @Volatile
    private var worker: Thread? = null

    private var activeDay: String = ""
    private var activeFile: File? = null
    private var activeIndex: Int = 1

    fun init(context: Context) {
        val target = File(context.applicationContext.filesDir, DIR_NAME)
        target.mkdirs()
        dir = target
        cleanup(target)
        startWorker()
    }

    fun logDir(context: Context): File =
        File(context.applicationContext.filesDir, DIR_NAME).apply { mkdirs() }

    fun append(line: String) {
        if (dir == null) return
        if (worker?.isAlive != true) startWorker()
        // 队列满（日志风暴）时直接丢弃：宁可少一行日志，也不阻塞业务线程
        queue.offer(line)
    }

    /** 崩溃用：同步写文件，不依赖队列线程是否还活着。 */
    fun appendCrashBlock(text: String) {
        val target = dir ?: return
        runCatching { writeSync(target, text) }
    }

    fun stamp(millis: Long): String = stampFormat.format(Date(millis))

    fun files(): List<File> = dir?.let { filesIn(it) }.orEmpty()

    /** 按「日期 → 滚动序号」升序枚举当天与历史文件（旧 → 新）。 */
    internal fun filesIn(target: File): List<File> =
        target.listFiles { file -> file.isFile && file.name.startsWith("app-") && file.name.endsWith(".log") }
            .orEmpty()
            .sortedWith(compareBy({ dayOf(it) }, { indexOf(it) }))

    /**
     * 清理：先按 7 天窗口删，再按总量 10 MB 从最旧删到不超限。
     * 至少保留一份（最新）文件，否则清完就没有任何现场可查。
     */
    internal fun cleanup(target: File) {
        if (filesIn(target).isEmpty()) return
        val now = System.currentTimeMillis()
        filesIn(target).forEach { file ->
            val dayStart = runCatching { dayFormat.parse(dayOf(file))?.time }.getOrNull()
            val age = now - (dayStart ?: file.lastModified())
            if (age > RETENTION_DAYS * DAY_MILLIS) file.delete()
        }
        var remaining = filesIn(target)
        var total = remaining.sumOf { it.length() }
        while (remaining.size > 1 && total > MAX_TOTAL_BYTES) {
            val oldest = remaining.first()
            total -= oldest.length()
            oldest.delete()
            remaining = remaining.drop(1)
        }
    }

    private fun startWorker() {
        synchronized(fileLock) {
            if (worker?.isAlive == true) return
            val thread = Thread({
                while (true) {
                    val first = try {
                        queue.take()
                    } catch (_: InterruptedException) {
                        return@Thread
                    }
                    val batch = StringBuilder(first)
                    var extra = 0
                    while (extra < 128) {
                        val next = queue.poll() ?: break
                        batch.append('\n').append(next)
                        extra++
                    }
                    val target = dir ?: continue
                    runCatching { writeSync(target, batch.toString()) }
                }
            }, "shiroha-log-writer").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
            worker = thread
            thread.start()
        }
    }

    private fun writeSync(target: File, payload: String) {
        synchronized(fileLock) {
            target.mkdirs()
            val file = activeFileFor(target, payload.toByteArray(Charsets.UTF_8).size.toLong())
            FileOutputStream(file, true).use { stream ->
                stream.write(payload.toByteArray(Charsets.UTF_8))
                stream.write('\n'.code)
            }
        }
    }

    /**
     * 按日期选文件；发现「当前大小 + 本次内容」会超过 2 MB 就滚动到 `app-YYYY-MM-DD-2.log`。
     * 先判后写，保证单个文件真的不超过 [MAX_FILE_BYTES]（而不是写完才超）。
     */
    private fun activeFileFor(target: File, incoming: Long): File {
        val day = dayFormat.format(Date())
        if (day != activeDay) {
            activeDay = day
            activeIndex = 1
            activeFile = File(target, fileName(day, 1))
        }
        var file = activeFile ?: File(target, fileName(day, 1)).also { activeFile = it }
        var guard = 0
        while (file.length() > 0 && file.length() + incoming > MAX_FILE_BYTES && guard < 100) {
            activeIndex++
            file = File(target, fileName(day, activeIndex))
            activeFile = file
            guard++
        }
        return file
    }

    private fun fileName(day: String, index: Int): String =
        if (index <= 1) "app-$day.log" else "app-$day-$index.log"

    /** `app-2026-12-15-3.log` → `2026-12-15`。 */
    private fun dayOf(file: File): String {
        val cleaned = file.name.removePrefix("app-").removeSuffix(".log")
        return if (cleaned.length >= 10) cleaned.take(10) else cleaned
    }

    /** `app-2026-12-15.log` → 1；`app-2026-12-15-3.log` → 3。 */
    private fun indexOf(file: File): Int {
        val cleaned = file.name.removePrefix("app-").removeSuffix(".log")
        if (cleaned.length <= 10) return 1
        return cleaned.removePrefix(cleaned.take(10)).trimStart('-').toIntOrNull() ?: 1
    }

    /** 单测用：重置写入锚点并断开目录绑定。 */
    internal fun resetForTest() {
        synchronized(fileLock) {
            activeDay = ""
            activeFile = null
            activeIndex = 1
            dir = null
            queue.clear()
        }
    }

    /** 单测用：等队列排空（写盘线程异步，断言文件内容前必须等）。 */
    internal fun awaitIdleForTest(millis: Long = 3_000) {
        val deadline = System.currentTimeMillis() + millis
        while (System.currentTimeMillis() < deadline) {
            if (queue.isEmpty()) {
                Thread.sleep(40)
                if (queue.isEmpty()) return
            } else {
                Thread.sleep(10)
            }
        }
    }

    fun isWorkerAlive(): Boolean = worker?.isAlive == true

    fun dirOrNull(): File? = dir
}
