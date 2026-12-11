package com.yiqiu.shirohaquiz.sync.webdav.sync

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.ReviewLogEntity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地对账清单 `remote_manifest.json`。
 *
 * 只记录「上次成功同步时两侧的样子」，不记录任何题目正文，所以体积极小（一条几十字节），
 * 放在 filesDir 而不是 SharedPreferences：清单会随备份数量增长，prefs 的全量重写不合适。
 */
data class SyncManifest(
    val remote: Map<String, RemoteSnapshot> = emptyMap(),
    val baseRemote: RemoteSnapshot? = null,
    val baseLocalSha: String? = null,
    val baseLocalSize: Long = 0L,
    val localChangedAt: Long = 0L,
    /** 最近一次观察到的本地内容指纹；与 [baseLocalSha] 不同即代表本地被改过。 */
    val localPendingSha: String? = null,
    val reviewLogSha: String? = null,
    val lastSyncAt: Long = 0L
) {
    fun withRemote(states: Collection<RemoteSnapshot>) = copy(remote = states.associateBy { it.fileName })
}

object SyncManifestCodec {

    fun encode(manifest: SyncManifest): String = JSONObject().apply {
        put("version", 1)
        put("lastSyncAt", manifest.lastSyncAt)
        put("baseLocalSha", manifest.baseLocalSha ?: JSONObject.NULL)
        put("baseLocalSize", manifest.baseLocalSize)
        put("localChangedAt", manifest.localChangedAt)
        put("localPendingSha", manifest.localPendingSha ?: JSONObject.NULL)
        put("reviewLogSha", manifest.reviewLogSha ?: JSONObject.NULL)
        put("baseRemote", manifest.baseRemote?.let(::encodeRemote) ?: JSONObject.NULL)
        put("remote", JSONArray().apply {
            manifest.remote.values.sortedBy { it.fileName }.forEach { put(encodeRemote(it)) }
        })
    }.toString()

    fun decode(raw: String?): SyncManifest {
        if (raw.isNullOrBlank()) return SyncManifest()
        return runCatching {
            val root = JSONObject(raw)
            val remote = root.optJSONArray("remote")?.let { array ->
                (0 until array.length()).mapNotNull { index -> decodeRemote(array.optJSONObject(index)) }
            }.orEmpty()
            SyncManifest(
                remote = remote.associateBy { it.fileName },
                baseRemote = decodeRemote(root.optJSONObject("baseRemote")),
                baseLocalSha = root.optString("baseLocalSha").takeIf { it.isNotBlank() && it != "null" },
                baseLocalSize = root.optLong("baseLocalSize", 0L),
                localChangedAt = root.optLong("localChangedAt", 0L),
                localPendingSha = root.optString("localPendingSha").takeIf { it.isNotBlank() && it != "null" },
                reviewLogSha = root.optString("reviewLogSha").takeIf { it.isNotBlank() && it != "null" },
                lastSyncAt = root.optLong("lastSyncAt", 0L)
            )
        }.getOrDefault(SyncManifest())
    }

    private fun encodeRemote(snapshot: RemoteSnapshot) = JSONObject().apply {
        put("name", snapshot.fileName)
        put("etag", snapshot.etag ?: JSONObject.NULL)
        put("size", snapshot.sizeBytes ?: JSONObject.NULL)
        put("modifiedAt", snapshot.modifiedAt ?: JSONObject.NULL)
    }

    private fun decodeRemote(json: JSONObject?): RemoteSnapshot? {
        if (json == null) return null
        val name = json.optString("name").takeIf { it.isNotBlank() } ?: return null
        return RemoteSnapshot(
            fileName = name,
            etag = json.optString("etag").takeIf { it.isNotBlank() && it != "null" },
            sizeBytes = if (json.has("size") && !json.isNull("size")) json.optLong("size") else null,
            modifiedAt = if (json.has("modifiedAt") && !json.isNull("modifiedAt")) json.optLong("modifiedAt") else null
        )
    }
}

/** 清单落盘。写入走临时文件 + rename，进程被杀不会留下半截 JSON。 */
class SyncManifestStore(context: Context) {
    private val root = File(context.filesDir, "webdav_sync")
    private val file = File(root, "remote_manifest.json")

    fun load(): SyncManifest = SyncManifestCodec.decode(runCatching { file.readText() }.getOrNull())

    fun save(manifest: SyncManifest) {
        check(root.isDirectory || root.mkdirs()) { "无法创建同步清单目录。" }
        val temporary = File(root, "remote_manifest.json.tmp")
        temporary.writeText(SyncManifestCodec.encode(manifest))
        if (!temporary.renameTo(file)) {
            file.delete()
            check(temporary.renameTo(file)) { "同步清单写入失败。" }
        }
    }
}

/** 冲突文件名，形如 `backup.conflict-20261211-093015.json`。 */
object SyncConflictNames {
    private const val PREFIX = "backup.conflict-"

    fun stamp(millis: Long): String =
        SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(millis))

    /** 远端名必须保持 `shiroha-quiz-backup-` 前缀，否则上传会被文件名白名单挡住。 */
    fun remoteName(millis: Long): String = "shiroha-quiz-backup-conflict-${stamp(millis)}.json"

    fun localName(millis: Long): String = "$PREFIX${stamp(millis)}.json"
}

/**
 * review_log 是 append-only 结构，两端各自新增时直接做集合并集，
 * 用 (bankId, questionId, reviewTime, rating) 作去重键：同一道题同一毫秒同一评分
 * 视为同一条记录，重复记录只会来自重放。
 */
object ReviewLogMerger {

    fun merge(local: List<ReviewLogEntity>, remote: List<ReviewLogEntity>): List<ReviewLogEntity> {
        if (remote.isEmpty()) return emptyList()
        val seen = local.mapTo(HashSet(local.size * 2)) { key(it) }
        val added = ArrayList<ReviewLogEntity>()
        remote.forEach { entry ->
            if (seen.add(key(entry))) added.add(entry.copy(id = 0L))
        }
        return added
    }

    fun key(entry: ReviewLogEntity): String =
        "${entry.bankId}\u0001${entry.questionId}\u0001${entry.reviewTime}\u0001${entry.rating}"

    fun encode(entries: List<ReviewLogEntity>): String = JSONObject().apply {
        put("kind", "shiroha_quiz_review_log")
        put("version", 1)
        put("logs", JSONArray().apply {
            entries.forEach { entry ->
                put(JSONObject().apply {
                    put("bankId", entry.bankId)
                    put("questionId", entry.questionId)
                    put("rating", entry.rating)
                    put("reviewTime", entry.reviewTime)
                    put("durationMs", entry.durationMs)
                    put("intervalDays", entry.intervalDays)
                    put("stabilityBefore", entry.stabilityBefore ?: JSONObject.NULL)
                    put("stabilityAfter", entry.stabilityAfter ?: JSONObject.NULL)
                })
            }
        })
    }.toString()

    fun decode(raw: String): List<ReviewLogEntity> = runCatching {
        val array = JSONObject(raw).optJSONArray("logs") ?: return emptyList()
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val bankId = item.optString("bankId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val questionId = item.optString("questionId").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val reviewTime = item.optLong("reviewTime", 0L).takeIf { it > 0L } ?: return@mapNotNull null
            val rating = item.optInt("rating", 0).takeIf { it in 1..4 } ?: return@mapNotNull null
            ReviewLogEntity(
                id = 0L,
                bankId = bankId,
                questionId = questionId,
                rating = rating,
                reviewTime = reviewTime,
                durationMs = item.optLong("durationMs", 0L).coerceAtLeast(0L),
                intervalDays = item.optDouble("intervalDays", 0.0),
                stabilityBefore = if (item.has("stabilityBefore") && !item.isNull("stabilityBefore")) item.optDouble("stabilityBefore") else null,
                stabilityAfter = if (item.has("stabilityAfter") && !item.isNull("stabilityAfter")) item.optDouble("stabilityAfter") else null
            )
        }
    }.getOrDefault(emptyList())
}