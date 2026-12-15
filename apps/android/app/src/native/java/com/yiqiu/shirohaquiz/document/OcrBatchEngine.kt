package com.yiqiu.shirohaquiz.document

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import com.yiqiu.shirohaquiz.core.logging.AppLog
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * 单个文件的真实识别流程（Round 12）。
 *
 * 「上传 → 轮询 → 下载 → 解码」这四步与 Round 8 的单 PDF 流程同源，但这里不为任何一次
 * 上传建立长期状态：任务状态全在 [OcrBatchQueue] 里，本类只负责把一次文件处理跑完。
 * 这样「取消队列」只需要取消协程 + 置位标志，不存在需要清理的服务端句柄。
 */
class OcrBatchEngine(
    private val context: Context,
    private val client: MinerUClient = MinerUClient()
) {

    suspend fun recognize(
        task: OcrBatchTask,
        settings: MinerUSettings,
        token: String,
        onPhase: (OcrTaskStatus, Float) -> Unit
    ): String {
        AppLog.i(
            "OCR",
            "开始识别 ${task.fileName}：${OcrFileSupport.fileTypeOf(task.fileName)} / ${task.sizeBytes} B / " +
                "模式 ${settings.mode} / OCR=${settings.isOcr}"
        )
        val cleanRange = settings.pageRange.filterNot(Char::isWhitespace)
        // Round 13：用户勾了「导出 Word」时，精准模式顺带向 MinerU 要一份原生 docx
        val requestSettings = if (settings.mode == MinerUMode.PRECISE &&
            OcrExportFormat.DOCX in selectedFormats(settings.exportFormats) &&
            "docx" !in settings.extraFormats
        ) {
            settings.copy(extraFormats = settings.extraFormats + "docx")
        } else {
            settings
        }
        val source = withContext(Dispatchers.IO) { copyToPrivateStorage(task, settings) }
        try {
            onPhase(OcrTaskStatus.UPLOADING, 0.02f)
            val ticket = withContext(Dispatchers.IO) {
                if (settings.mode == MinerUMode.FREE) {
                    client.requestFreeUpload(task.fileName, settings)
                } else {
                    client.requestPreciseUpload(
                        fileName = task.fileName,
                        token = token,
                        settings = requestSettings,
                        dataId = "shiroha_${UUID.randomUUID()}"
                    )
                }
            }
            rememberIds(task.id, ticket)
            val totalBytes = source.length().coerceAtLeast(1L)
            withContext(Dispatchers.IO) {
                client.uploadSignedFile(ticket.uploadUrl, source) { bytes ->
                    onPhase(OcrTaskStatus.UPLOADING, 0.02f + 0.48f * (bytes.toFloat() / totalBytes).coerceIn(0f, 1f))
                }
            }
            onPhase(OcrTaskStatus.PARSING, 0.55f)
            val resultUrl = pollUntilDone(task, settings, token, onPhase)
                ?: throw MinerUException("MinerU 未返回识别结果地址。")

            val rawFile = File(
                recognitionDir(),
                "batch_${task.id}${if (settings.mode == MinerUMode.FREE) ".md" else ".zip"}"
            )
            val decoded = withContext(Dispatchers.IO) {
                client.download(
                    url = resultUrl,
                    destination = rawFile,
                    maxBytes = if (settings.mode == MinerUMode.FREE) MAX_RESULT_BYTES else MAX_ZIP_BYTES
                )
                if (settings.mode == MinerUMode.FREE) {
                    MinerUResultDecoder.decodeFreeMarkdown(rawFile)
                } else {
                    MinerUResultDecoder.decodePreciseZip(
                        rawFile,
                        File(recognitionDir(), "batch_${task.id}_images")
                    )
                }
            }
            // Round 13：把 ZIP 里的 docx 单独留档，导出时直接复用，避免二次生成
            decoded.docxBytes?.let { bytes ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        File(recognitionDir(), "batch_${task.id}.docx").writeBytes(bytes)
                    }.onFailure { AppLog.w("OCR", "保存 MinerU 原始 docx 失败 ${task.fileName}", it) }
                }
            }
            onPhase(OcrTaskStatus.PARSING, 0.95f)
            rawFile.delete()
            val text = decoded.importText.trim()
            if (text.isBlank()) throw MinerUResultException("识别结果为空，可能是纯图片页或文件无法解析。")
            return text
        } finally {
            sessionIds.remove(task.id)
            source.delete()
        }
    }

    fun cancel() {
        client.cancelActiveRequests()
    }

    private suspend fun pollUntilDone(
        task: OcrBatchTask,
        settings: MinerUSettings,
        token: String,
        onPhase: (OcrTaskStatus, Float) -> Unit
    ): String? {
        var attempts = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            if (attempts++ > MAX_POLL_ATTEMPTS) {
                throw MinerUException("解析超时，请稍后重试该文件。")
            }
            val status = withContext(Dispatchers.IO) {
                if (settings.mode == MinerUMode.FREE) {
                    client.queryFree(taskIdOf(task) ?: throw MinerUException("缺少 MinerU task_id。"))
                } else {
                    client.queryPrecise(
                        batchId = batchIdOf(task) ?: throw MinerUException("缺少 MinerU batch_id。"),
                        token = token,
                        fileName = task.fileName
                    )
                }
            }
            when (status.state.lowercase()) {
                "done" -> return status.resultUrl
                "failed" -> throw MinerUException(
                    listOfNotNull(status.errorCode, status.errorMessage).joinToString("：")
                        .ifBlank { "MinerU 解析失败。" }
                )
                "running", "converting" -> {
                    val ratio = if (status.totalPages > 0) {
                        status.extractedPages.toFloat() / status.totalPages
                    } else {
                        (attempts / 20f).coerceIn(0f, 0.9f)
                    }
                    onPhase(OcrTaskStatus.PARSING, 0.55f + 0.35f * ratio.coerceIn(0f, 1f))
                }
                else -> onPhase(OcrTaskStatus.PARSING, 0.55f)
            }
            delay(POLL_INTERVAL_MILLIS)
        }
    }

    // 轮询需要服务端 id，但 OcrBatchTask 的公开字段里没有——用「本次处理会话」保存，
    // 避免把服务端 id 泄漏到界面/持久化模型里去。
    private val sessionIds = java.util.concurrent.ConcurrentHashMap<String, Pair<String?, String?>>()

    private fun taskIdOf(task: OcrBatchTask): String? = sessionIds[task.id]?.first

    private fun batchIdOf(task: OcrBatchTask): String? = sessionIds[task.id]?.second

    private fun rememberIds(taskId: String, ticket: MinerUUploadTicket) {
        sessionIds[taskId] = ticket.taskId to ticket.batchId
    }

    private fun copyToPrivateStorage(task: OcrBatchTask, settings: MinerUSettings): File {
        val ext = OcrFileSupport.extensionOf(task.fileName).ifBlank { "pdf" }
        val destination = File(recognitionDir(), "source_${UUID.randomUUID()}.$ext")
        val maxBytes = if (settings.mode == MinerUMode.FREE) {
            OcrFileSupport.FREE_MAX_BYTES
        } else {
            OcrFileSupport.PRECISE_MAX_BYTES
        }
        try {
            context.contentResolver.openInputStream(task.uri)?.use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        total += read
                        if (total > maxBytes) throw IllegalArgumentException("文件超过当前模式的大小上限。")
                        output.write(buffer, 0, read)
                    }
                }
            } ?: throw IllegalArgumentException("无法读取所选文件：${task.fileName}。")
        } catch (error: Throwable) {
            AppLog.e("OcrBatch", "复制所选文件到私有目录失败 ${task.fileName}（${task.sizeBytes} B）", error)
            AppLog.flush()
            destination.delete()
            throw error
        }
        if (destination.length() <= 0L) {
            AppLog.e("OcrBatch", "文件为空 ${task.fileName}")
            destination.delete()
            throw IllegalArgumentException("文件为空：${task.fileName}。")
        }
        return destination
    }

    private fun recognitionDir(): File =
        File(context.noBackupFilesDir, "document_recognition").apply { mkdirs() }

    companion object {
        private const val POLL_INTERVAL_MILLIS = 3_000L
        private const val MAX_POLL_ATTEMPTS = 240
        private const val MAX_RESULT_BYTES = 24L * 1024L * 1024L
        private const val MAX_ZIP_BYTES = 250L * 1024L * 1024L

        /** 读 PDF 页数；非 PDF 返回 null（页数交给 MinerU 自己判断）。 */
        fun pageCountOf(context: Context, uri: Uri, fileName: String): Int? {
            if (OcrFileSupport.extensionOf(fileName) != "pdf") return null
            return runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                    PdfRenderer(descriptor).use { it.pageCount }
                }
            }.onFailure {
                // 读不到页数不影响识别（MinerU 自己判断），但要有记录，避免「页数总是 0」没人知道为什么。
                AppLog.w("OcrBatch", "读取 PDF 页数失败 $fileName", it)
            }.getOrNull()
        }

        /** 取文件名与大小；读不到就退回 URI 末段。 */
        fun describe(context: Context, uri: Uri): Pair<String, Long> {
            var name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
            var size = -1L
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex >= 0) name = cursor.getString(nameIndex).orEmpty().ifBlank { name }
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                    }
                }
            }.onFailure {
                AppLog.w("OcrBatch", "读取文件元信息失败，退回 URI 末段 $uri", it)
            }
            if (name.isBlank()) name = "document"
            return name to size
        }
    }
}
