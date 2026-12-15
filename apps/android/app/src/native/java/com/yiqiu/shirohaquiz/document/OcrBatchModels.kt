package com.yiqiu.shirohaquiz.document

import android.net.Uri

/**
 * 批量识别的单个任务（Round 12）。
 *
 * 之所以不用 `DocumentRecognitionTask`：那个模型是「一次一个 PDF、有服务端 task_id、
 * 可暂停查询」的长任务，而批量队列要的是「N 个文件、串行跑、每个可单独重试/移除」。
 * 两者的生命周期语义不同，硬塞进同一个 data class 只会让字段互相污染。
 */
data class OcrBatchTask(
    val id: String,
    val uri: Uri,
    val fileName: String,
    val sizeBytes: Long,
    val pageCount: Int? = null,
    val status: OcrTaskStatus = OcrTaskStatus.PENDING,
    val progress: Float = 0f,
    val resultMarkdown: String? = null,
    val errorMessage: String? = null,
    val note: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val isFinished: Boolean
        get() = status == OcrTaskStatus.SUCCESS || status == OcrTaskStatus.FAILED || status == OcrTaskStatus.CANCELLED
}

enum class OcrTaskStatus {
    PENDING,
    UPLOADING,
    PARSING,
    SUCCESS,
    FAILED,
    CANCELLED;

    val isRunning: Boolean get() = this == UPLOADING || this == PARSING
}

/**
 * MinerU 支持的扩展名与模式限制。
 *
 * 单测只关心「这个文件能不能进队列、为什么不能」，所以这里全是纯函数，不碰 Context。
 */
object OcrFileSupport {

    val EXTENSIONS: Set<String> = setOf(
        "pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx", "csv",
        "png", "jpg", "jpeg", "webp", "gif", "bmp"
    )

    /** 文件选择器的 MIME 白名单，末尾一条用通配符覆盖全部常见图片格式。 */
    val MIME_TYPES: Array<String> = arrayOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "text/csv",
        "image/*"
    )

    fun extensionOf(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase()

    fun isSupported(fileName: String): Boolean = extensionOf(fileName) in EXTENSIONS

    /** 直传给 MinerU 的 `file_type`，绝不写死 pdf。 */
    fun fileTypeOf(fileName: String): String {
        val ext = extensionOf(fileName)
        return when (ext) {
            "jpg", "jpeg" -> "jpg"
            else -> ext
        }
    }

    fun isImage(fileName: String): Boolean = extensionOf(fileName) in IMAGE_EXTENSIONS

    private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

    const val FREE_MAX_BYTES = 10_000_000L
    const val PRECISE_MAX_BYTES = 200_000_000L
    const val FREE_MAX_PAGES = 20
    const val PRECISE_MAX_PAGES = 200

    /**
     * 本地预检：返回不可入队的理由，null 表示通过。
     *
     * `hasPageRange` 为 true 时页数上限交给页码范围控制（用户可以用 1-20 选一部分），
     * 否则才按整份文件的页数做限制。
     */
    fun limitError(
        mode: MinerUMode,
        fileName: String,
        sizeBytes: Long,
        pageCount: Int?,
        hasPageRange: Boolean
    ): String? {
        if (!isSupported(fileName)) {
            return "不支持的格式：${extensionOf(fileName).ifBlank { "未知" }}。支持 PDF、Word、PPT、Excel、CSV 与常见图片。"
        }
        if (sizeBytes <= 0L) return "文件为空或不可读。"
        val maxBytes = if (mode == MinerUMode.FREE) FREE_MAX_BYTES else PRECISE_MAX_BYTES
        if (sizeBytes > maxBytes) {
            return if (mode == MinerUMode.FREE) {
                "免费模式单文件上限 10MB，请切换精准模式或压缩文件。"
            } else {
                "精准模式单文件上限 200MB。"
            }
        }
        val maxPages = if (mode == MinerUMode.FREE) FREE_MAX_PAGES else PRECISE_MAX_PAGES
        if (!hasPageRange && pageCount != null && pageCount > maxPages) {
            return if (mode == MinerUMode.FREE) {
                "该文件共 $pageCount 页，免费模式一次最多 20 页；请填写页码范围或切换精准模式。"
            } else {
                "该文件共 $pageCount 页，精准模式一次最多 200 页；请填写页码范围。"
            }
        }
        return null
    }
}
