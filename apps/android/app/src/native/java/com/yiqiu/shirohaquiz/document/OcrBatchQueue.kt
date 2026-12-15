package com.yiqiu.shirohaquiz.document

import com.yiqiu.shirohaquiz.core.logging.AppLog
import kotlinx.coroutines.CancellationException

/**
 * MinerU 批量识别的串行状态机（Round 12）。
 *
 * 三条约束决定了它的形状：
 * 1. **串行**：一次只跑一个文件，避免同一时刻打满 MinerU 的免费配额；
 * 2. **失败隔离**：单个文件出错只把它自己标成 FAILED，队列继续往下走；
 * 3. **可取消**：取消后当前任务与尚未开始的任务都落到 CANCELLED，不出现「取消了一半还在跑」。
 *
 * 真正的网络/解码动作由构造时传入的 [runner] 完成，所以这个类不依赖 Android，
 * 可以在纯单测里用假 runner 跑完整状态迁移。
 */
class OcrBatchQueue(
    private val runner: suspend (
        task: OcrBatchTask,
        settings: MinerUSettings,
        token: String,
        onPhase: (OcrTaskStatus, Float) -> Unit
    ) -> String
) {

    data class RunSummary(
        val succeeded: Int = 0,
        val failed: Int = 0,
        val cancelled: Int = 0
    ) {
        val isEmpty: Boolean get() = succeeded == 0 && failed == 0 && cancelled == 0
    }

    var tasks: List<OcrBatchTask> = emptyList()
        private set

    var isRunning: Boolean = false
        private set

    @Volatile
    private var cancelled = false

    /** 任何状态变化后回调（Manager 用它把快照同步到 Compose 状态与磁盘）。 */
    var onChange: (() -> Unit)? = null

    val totalCount: Int get() = tasks.size
    val completedCount: Int get() = tasks.count { it.isFinished }
    val successCount: Int get() = tasks.count { it.status == OcrTaskStatus.SUCCESS }
    val hasPending: Boolean get() = tasks.any { it.status == OcrTaskStatus.PENDING }
    val runningTask: OcrBatchTask? get() = tasks.firstOrNull { it.status.isRunning }

    fun add(newTasks: List<OcrBatchTask>) {
        if (newTasks.isEmpty()) return
        tasks = tasks + newTasks
        notifyChanged()
    }

    fun remove(id: String) {
        if (tasks.none { it.id == id }) return
        tasks = tasks.filterNot { it.id == id }
        notifyChanged()
    }

    /** 只清掉已经结束的项，保留未开始/进行中的。 */
    fun clearFinished() {
        val keep = tasks.filterNot { it.isFinished }
        if (keep.size == tasks.size) return
        tasks = keep
        notifyChanged()
    }

    /** 把失败项重新排队（结果与错误一起清空）。 */
    fun retry(id: String) {
        if (isRunning) return
        val target = tasks.firstOrNull { it.id == id } ?: return
        if (target.status != OcrTaskStatus.FAILED && target.status != OcrTaskStatus.CANCELLED) return
        update(id) {
            it.copy(
                status = OcrTaskStatus.PENDING,
                progress = 0f,
                errorMessage = null,
                resultMarkdown = null,
                updatedAt = System.currentTimeMillis()
            )
        }
    }

    /** 用户点「取消队列」：当前与剩余任务都将被标记为 CANCELLED。 */
    fun cancelAll() {
        cancelled = true
        tasks = tasks.map {
            if (it.status == OcrTaskStatus.PENDING) {
                it.copy(status = OcrTaskStatus.CANCELLED, errorMessage = "已取消", updatedAt = System.currentTimeMillis())
            } else {
                it
            }
        }
        notifyChanged()
    }

    /** 恢复未完成队列：上次被中断的 UPLOADING/PARSING 退回 PENDING，便于重新提交。 */
    fun resetInterrupted() {
        if (tasks.none { it.status.isRunning }) return
        tasks = tasks.map {
            if (it.status.isRunning) {
                it.copy(
                    status = OcrTaskStatus.PENDING,
                    progress = 0f,
                    errorMessage = "上次运行被中断，可重新提交。",
                    updatedAt = System.currentTimeMillis()
                )
            } else {
                it
            }
        }
        notifyChanged()
    }

    /**
     * 串行跑完所有 PENDING 项。[token] 在免费模式下可为空串。
     */
    suspend fun runAll(settings: MinerUSettings, token: String): RunSummary {
        if (isRunning) return RunSummary()
        cancelled = false
        isRunning = true
        var succeeded = 0
        var failed = 0
        try {
            while (true) {
                val next = tasks.firstOrNull { it.status == OcrTaskStatus.PENDING } ?: break
                if (cancelled) {
                    markRemainingCancelled()
                    break
                }
                update(next.id) {
                    it.copy(status = OcrTaskStatus.UPLOADING, progress = 0f, errorMessage = null)
                }
                try {
                    val markdown = runner(next, settings, token) { status, progress ->
                        update(next.id) { current ->
                            if (current.status == OcrTaskStatus.CANCELLED) current
                            else current.copy(
                                status = status,
                                progress = progress.coerceIn(0f, 1f)
                            )
                        }
                    }
                    update(next.id) {
                        it.copy(
                            status = OcrTaskStatus.SUCCESS,
                            progress = 1f,
                            resultMarkdown = markdown,
                            errorMessage = null,
                            updatedAt = System.currentTimeMillis()
                        )
                    }
                    succeeded++
                    AppLog.i("OCR", "识别完成 ${next.fileName}，${markdown.length} 字")
                } catch (cancelledRun: CancellationException) {
                    AppLog.w("OCR", "识别被取消 ${next.fileName}")
                    update(next.id) {
                        it.copy(status = OcrTaskStatus.CANCELLED, errorMessage = "已取消", updatedAt = System.currentTimeMillis())
                    }
                    markRemainingCancelled()
                    throw cancelledRun
                } catch (error: Throwable) {
                    // Round 12.3：失败即刷盘，避免用户直接杀进程时日志还在队列里。
                    AppLog.e("OcrBatch", "识别失败 ${next.fileName}（${next.sizeBytes} B）", error)
                    AppLog.flush()
                    update(next.id) {
                        it.copy(
                            status = OcrTaskStatus.FAILED,
                            progress = 0f,
                            errorMessage = error.message?.takeIf { m -> m.isNotBlank() } ?: "识别失败",
                            updatedAt = System.currentTimeMillis()
                        )
                    }
                    failed++
                }
            }
        } finally {
            isRunning = false
            if (cancelled) markRemainingCancelled()
            notifyChanged()
        }
        val cancelledCount = tasks.count { it.status == OcrTaskStatus.CANCELLED }
        return RunSummary(succeeded = succeeded, failed = failed, cancelled = cancelledCount)
    }

    private fun markRemainingCancelled() {
        tasks = tasks.map {
            if (it.status == OcrTaskStatus.PENDING) {
                it.copy(status = OcrTaskStatus.CANCELLED, errorMessage = "已取消", updatedAt = System.currentTimeMillis())
            } else {
                it
            }
        }
    }

    private fun update(id: String, transform: (OcrBatchTask) -> OcrBatchTask) {
        var changed = false
        tasks = tasks.map {
            if (it.id == id) {
                val updated = transform(it)
                if (updated != it) changed = true
                updated
            } else {
                it
            }
        }
        if (changed) notifyChanged()
    }

    private fun notifyChanged() {
        onChange?.invoke()
    }
}
