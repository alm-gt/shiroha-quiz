package com.yiqiu.shirohaquiz.sync.webdav.sync

import android.content.Context
import android.util.Log
import com.yiqiu.shirohaquiz.core.logging.AppLog
import com.yiqiu.shirohaquiz.core.store.ReviewLogEntity
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.state.QuizRepository
import com.yiqiu.shirohaquiz.sync.webdav.WebDavCancellation
import com.yiqiu.shirohaquiz.sync.webdav.WebDavClient
import com.yiqiu.shirohaquiz.sync.webdav.WebDavCredentials
import com.yiqiu.shirohaquiz.sync.webdav.WebDavSettings
import com.yiqiu.shirohaquiz.sync.webdav.WebDavSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.security.MessageDigest

/** 同步结果码。冷启动同步只做提示，不弹窗、不阻塞导航。 */
enum class SyncCode {
    NOT_CONFIGURED,
    OFFLINE_TIMEOUT,
    IN_SYNC,
    UPLOADED,
    DOWNLOADED,
    CONFLICT_RESOLVED,
    FAILED
}

data class SyncOutcome(
    val code: SyncCode,
    val message: String,
    val uploadedBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val mergedReviewLogs: Int = 0,
    val conflictCopy: String? = null
) {
    val changed: Boolean get() = code in setOf(SyncCode.UPLOADED, SyncCode.DOWNLOADED, SyncCode.CONFLICT_RESOLVED)
}

/**
 * 本地优先的 WebDAV 差分同步。
 *
 * 流程：本地内容立即可用（不等待网络）→ 后台 PROPFIND Depth:1 拿目录属性 → 与
 * `remote_manifest.json` 对账 → 串行执行上传/下载 → 写回清单。
 * PROPFIND 3 秒不返回就放弃本轮，用户不会被网络卡住。
 */
class WebDavSyncEngine(
    private val context: Context,
    private val settingsStore: WebDavSettingsStore = WebDavSettingsStore(context),
    private val clientFactory: (WebDavSettings, WebDavCredentials) -> WebDavClient = { settings, credentials ->
        WebDavClient(settings.baseUrl, settings.remoteDirectory, credentials)
    },
    private val manifestStore: SyncManifestStore = SyncManifestStore(context),
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val appContext = context.applicationContext

    suspend fun sync(): SyncOutcome = coroutineScope {
        val settings = runCatching { settingsStore.load() }.getOrNull()
        if (settings == null || settings.baseUrl.isBlank() || settings.username.isBlank()) {
            AppLog.i("WebDAV", "未配置 WebDAV，跳过同步")
            return@coroutineScope SyncOutcome(SyncCode.NOT_CONFIGURED, "未配置 WebDAV，跳过同步。")
        }
        val credentials = runCatching { settingsStore.credentials() }.getOrNull()
            ?: return@coroutineScope SyncOutcome(SyncCode.NOT_CONFIGURED, "缺少 WebDAV 密码，跳过同步。")
        val client = clientFactory(settings, credentials)

        // ---- 1. 对账：3 秒超时即放弃，绝不阻塞
        val cancellation = WebDavCancellation()
        val request = async(Dispatchers.IO) { client.listForSync(cancellation) }
        val resources = withTimeoutOrNull(PROPFIND_TIMEOUT_MILLIS) { request.await() }
        if (resources == null) {
            cancellation.cancel()
            request.cancel()
            AppLog.w("WebDAV", "对账超时（3s 未响应），本轮跳过")
            return@coroutineScope SyncOutcome(SyncCode.OFFLINE_TIMEOUT, "服务器 3 秒未响应，本轮对账已跳过。")
        }

        val remoteBackups = resources.filter {
            it.fileName.endsWith(".json") && !it.fileName.contains("reviewlog") && !it.fileName.contains("conflict")
        }
        val remoteState = remoteBackups.maxByOrNull { it.modifiedAt ?: 0L }?.let {
            RemoteSnapshot(it.fileName, it.etag, it.sizeBytes, it.modifiedAt)
        }
        val remoteLogState = resources.firstOrNull { it.fileName == REVIEW_LOG_REMOTE_NAME }
            ?.let { RemoteSnapshot(it.fileName, it.etag, it.sizeBytes, it.modifiedAt) }

        // ---- 2. 本地快照（内容指纹，与 mtime 无关）
        val localJson = withContext(Dispatchers.Main.immediate) {
            runCatching {
                QuizRepository.init(appContext)
                QuizRepository.exportFullBackupJson()
            }.getOrNull()
        } ?: return@coroutineScope SyncOutcome(SyncCode.FAILED, "本地题库导出失败，跳过同步。")
        val localBytes = localJson.toByteArray(Charsets.UTF_8)
        val localSha = sha256(localBytes)

        var manifest = manifestStore.load()
        val now = clock()
        if (manifest.localPendingSha != localSha) {
            manifest = manifest.copy(localPendingSha = localSha, localChangedAt = now)
        }
        val localSnapshot = LocalSnapshot(SYNC_REMOTE_NAME, localSha, localBytes.size.toLong(), manifest.localChangedAt)

        val plan = SyncPlanner.plan(
            remote = remoteState,
            local = localSnapshot,
            baseRemote = manifest.baseRemote,
            baseLocalSha = manifest.baseLocalSha
        )

        val step = when (plan.direction) {
            SyncDirection.NONE -> SyncStep(
                SyncOutcome(
                    SyncCode.IN_SYNC,
                    if (plan.reason == SyncReason.EMPTY) "本地与云端都没有内容。" else "云端与本地一致，无需同步。"
                ),
                localSha
            )

            SyncDirection.UPLOAD -> SyncStep(upload(client, localBytes, plan, remoteState, cancellation), localSha)
            SyncDirection.DOWNLOAD -> download(client, remoteState!!, localBytes, plan, cancellation)
        }
        var outcome = step.outcome

        // ---- 3. review_log 合并（append-only 并集）
        val merged = runCatching { mergeReviewLogs(client, remoteLogState, cancellation) }.getOrElse { 0 }
        if (merged > 0) outcome = outcome.copy(mergedReviewLogs = merged)

        // ---- 4. 写回清单（上传后重新 stat 拿真实 etag，避免下一轮误判为远端变更）
        val finalRemote = when {
            plan.direction == SyncDirection.UPLOAD -> restate(client, cancellation) ?: RemoteSnapshot(
                SYNC_REMOTE_NAME, null, localBytes.size.toLong(), now
            )
            plan.direction == SyncDirection.DOWNLOAD && remoteState != null -> remoteState
            else -> remoteState
        }
        val finalLocalSha = step.localSha
        manifestStore.save(
            manifest.copy(
                remote = (resources.mapNotNull { resource ->
                    resource.fileName.takeIf { it.endsWith(".json") }?.let {
                        RemoteSnapshot(it, resource.etag, resource.sizeBytes, resource.modifiedAt)
                    }
                }.associateBy { it.fileName }).toMutableMap().apply {
                    finalRemote?.let { put(it.fileName, it) }
                },
                baseRemote = finalRemote,
                baseLocalSha = finalLocalSha,
                baseLocalSize = finalRemote?.sizeBytes ?: localBytes.size.toLong(),
                localPendingSha = finalLocalSha,
                localChangedAt = if (finalLocalSha != localSha) now else manifest.localChangedAt,
                lastSyncAt = now
            )
        )
        outcome
    }

    private data class SyncStep(val outcome: SyncOutcome, val localSha: String)

    private fun upload(
        client: WebDavClient,
        localBytes: ByteArray,
        plan: SyncPlan,
        remoteState: RemoteSnapshot?,
        cancellation: WebDavCancellation
    ): SyncOutcome {
        var conflictName: String? = null
        if (plan.keepLoserCopy && remoteState != null) {
            // 远端较旧：先把它改名留档，再覆盖。
            runCatching {
                val loser = client.downloadForSync(remoteState.fileName, cancellation)
                conflictName = SyncConflictNames.localName(clock())
                writeConflictCopy(loser, conflictName!!)
                client.uploadForSync(SyncConflictNames.remoteName(clock()), loser, cancellation)
            }.onFailure { Log.w(TAG, "冲突留档失败：${it.message}") }
        }
        client.uploadForSync(SYNC_REMOTE_NAME, localBytes, cancellation)
        return SyncOutcome(
            if (plan.keepLoserCopy) SyncCode.CONFLICT_RESOLVED else SyncCode.UPLOADED,
            if (plan.keepLoserCopy) "本地较新，已上传并保留云端旧版本副本。" else "已把本地改动上传到云端。",
            uploadedBytes = localBytes.size.toLong(),
            conflictCopy = conflictName
        )
    }

    private suspend fun download(
        client: WebDavClient,
        remote: RemoteSnapshot,
        localBytes: ByteArray,
        plan: SyncPlan,
        cancellation: WebDavCancellation
    ): SyncStep {
        val bytes = client.downloadForSync(remote.fileName, cancellation)
        // 先校验再落库：备份文件不安全/损坏时绝不覆盖本地。
        withContext(Dispatchers.Main.immediate) { QuizRepository.previewBackupBytes(bytes) }
        var conflictName: String? = null
        if (plan.keepLoserCopy) {
            conflictName = SyncConflictNames.localName(clock())
            writeConflictCopy(localBytes, conflictName)
            runCatching { client.uploadForSync(SyncConflictNames.remoteName(clock()), localBytes, cancellation) }
                .onFailure { Log.w(TAG, "冲突留档上传失败：${it.message}") }
        }
        val message = withContext(Dispatchers.Main.immediate) { QuizRepository.replaceContentFromBackupBytes(bytes) }
        if (message.startsWith("恢复失败")) return SyncStep(SyncOutcome(SyncCode.FAILED, message), sha256(localBytes))
        return SyncStep(
            SyncOutcome(
                if (plan.keepLoserCopy) SyncCode.CONFLICT_RESOLVED else SyncCode.DOWNLOADED,
                if (plan.keepLoserCopy) "云端较新，已恢复并保留本地旧版本副本。" else "已从云端拉取最新题库。",
                downloadedBytes = bytes.size.toLong(),
                conflictCopy = conflictName
            ),
            sha256(bytes)
        )
    }

    /** review_log：两端各自新增时按 reviewTime 合并去重，再回传到远端。 */
    private suspend fun mergeReviewLogs(
        client: WebDavClient,
        remoteLog: RemoteSnapshot?,
        cancellation: WebDavCancellation
    ): Int {
        val local = RoomStore.reviewLogs(limit = REVIEW_LOG_LIMIT)
        val remoteEntries: List<ReviewLogEntity> = if (remoteLog != null) {
            runCatching { ReviewLogMerger.decode(String(client.downloadForSync(REVIEW_LOG_REMOTE_NAME, cancellation), Charsets.UTF_8)) }
                .getOrDefault(emptyList())
        } else emptyList()
        val added = ReviewLogMerger.merge(local, remoteEntries)
        added.forEach { entry ->
            RoomStore.appendReviewLogBlocking(
                bankId = entry.bankId,
                questionId = entry.questionId,
                rating = entry.rating,
                reviewTime = entry.reviewTime,
                durationMs = entry.durationMs,
                intervalDays = entry.intervalDays,
                stabilityBefore = entry.stabilityBefore,
                stabilityAfter = entry.stabilityAfter
            )
        }
        val combined = RoomStore.reviewLogs(limit = REVIEW_LOG_LIMIT)
        val payload = ReviewLogMerger.encode(combined).toByteArray(Charsets.UTF_8)
        if (remoteLog == null || added.isNotEmpty()) {
            runCatching { client.uploadForSync(REVIEW_LOG_REMOTE_NAME, payload, cancellation) }
                .onFailure { Log.w(TAG, "复习日志回传失败：${it.message}") }
        }
        return added.size
    }

    private fun restate(client: WebDavClient, cancellation: WebDavCancellation): RemoteSnapshot? =
        runCatching {
            client.statFile(SYNC_REMOTE_NAME)?.let {
                RemoteSnapshot(it.fileName, it.etag, it.sizeBytes, it.modifiedAt)
            }
        }.getOrNull()

    private fun writeConflictCopy(bytes: ByteArray, name: String) {
        val dir = File(appContext.filesDir, "webdav_sync/conflict")
        if (dir.isDirectory || dir.mkdirs()) File(dir, name).writeBytes(bytes)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        private const val TAG = "WebDavSyncEngine"
        private const val PROPFIND_TIMEOUT_MILLIS = 3_000L
        private const val REVIEW_LOG_LIMIT = 100_000

        /** 云端同步槽位：一个固定名，其他 `shiroha-quiz-backup-*.json` 视为历史快照不参与对账。 */
        const val SYNC_REMOTE_NAME = "shiroha-quiz-backup-sync.json"
        const val REVIEW_LOG_REMOTE_NAME = "shiroha-quiz-backup-reviewlog.json"
    }
}

/**
 * 冷启动同步入口：进程内单飞 + 最小间隔，失败静默（不打断用户）。
 * 真正的工作在 IO 线程，调用方（MainActivity/Application）直接 fire-and-forget。
 */
object WebDavColdStartSync {
    private const val MIN_INTERVAL_MILLIS = 10 * 60 * 1000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var running = false
    @Volatile private var lastAttemptAt = 0L
    @Volatile var lastOutcome: SyncOutcome? = null
        private set

    fun trigger(context: Context) {
        val now = System.currentTimeMillis()
        if (running || now - lastAttemptAt < MIN_INTERVAL_MILLIS) return
        running = true
        lastAttemptAt = now
        val app = context.applicationContext
        scope.launch {
            try {
                lastOutcome = WebDavSyncEngine(app).sync()
                Log.i("WebDavColdStartSync", "冷启动对账完成：${lastOutcome?.code} ${lastOutcome?.message}")
                AppLog.i("WebDAV", "冷启动对账完成：${lastOutcome?.code} ${lastOutcome?.message}")
            } catch (error: Throwable) {
                Log.w("WebDavColdStartSync", "冷启动对账失败：${error.message}")
                AppLog.e("WebDAV", "冷启动对账失败", error)
            } finally {
                running = false
            }
        }
    }

    /** 手动“立即对账”走这里，绕过间隔限制。 */
    suspend fun syncNow(context: Context): SyncOutcome =
        WebDavSyncEngine(context.applicationContext).sync().also { lastOutcome = it }
}