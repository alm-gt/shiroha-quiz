package com.yiqiu.shirohaquiz.sync.webdav.sync

/**
 * 纯函数差分对账器。
 *
 * 同步不在服务端做增量，而是「本地优先 + PROPFIND 对账」：
 * 远端只提供文件属性（etag / lastModified / size），本地保存一份上次对账的清单，
 * 两侧分别与自己那次快照比，得出谁变了。没有任何数据库触发器或服务端插件依赖，
 * 坚果云、Nextcloud 这类标准 WebDAV 都能直接跑。
 *
 * 这里刻意不含 Android 依赖，便于单元测试穷举组合。
 */

/** 远端文件快照。etag 为空时退化为 lastModified + size 比较。 */
data class RemoteSnapshot(
    val fileName: String,
    val etag: String? = null,
    val sizeBytes: Long? = null,
    val modifiedAt: Long? = null
)

/** 本地快照。sha256 是内容指纹，比 mtime 可靠（恢复备份后 mtime 会变、内容不变）。 */
data class LocalSnapshot(
    val fileName: String,
    val sha256: String,
    val sizeBytes: Long,
    val changedAt: Long
)

enum class SyncDirection { NONE, DOWNLOAD, UPLOAD }

enum class SyncReason {
    /** 两侧都没有。 */
    EMPTY,
    /** 两侧一致。 */
    IN_SYNC,
    /** 远端新增（本地清单里没有这条）。 */
    REMOTE_ADDED,
    /** 远端属性变化。 */
    REMOTE_UPDATED,
    /** 本地内容变化，远端没动。 */
    LOCAL_UPDATED,
    /** 仅本地有。 */
    LOCAL_ONLY,
    /** 仅远端有。 */
    REMOTE_ONLY,
    /** 两侧都变，取较新一侧。 */
    CONFLICT_REMOTE_NEWER,
    CONFLICT_LOCAL_NEWER
}

data class SyncPlan(
    val direction: SyncDirection,
    val reason: SyncReason,
    /** 冲突：落败一侧要先改名留档，不能直接覆盖。 */
    val keepLoserCopy: Boolean = false
)

object SyncPlanner {

    /**
     * @param remote 远端当前状态，null 表示远端没有这个文件
     * @param local 本地当前状态，null 表示本地没有内容
     * @param baseRemote 上次成功同步时记录的远端状态
     * @param baseLocalSha 上次成功同步时记录的本地内容指纹
     */
    fun plan(
        remote: RemoteSnapshot?,
        local: LocalSnapshot?,
        baseRemote: RemoteSnapshot?,
        baseLocalSha: String?
    ): SyncPlan {
        if (remote == null && local == null) return SyncPlan(SyncDirection.NONE, SyncReason.EMPTY)
        if (remote == null) return SyncPlan(SyncDirection.UPLOAD, SyncReason.LOCAL_ONLY)
        if (local == null) return SyncPlan(SyncDirection.DOWNLOAD, SyncReason.REMOTE_ONLY)

        val remoteChanged = when {
            baseRemote == null -> false // 首次对账且有基线内容时按下面的本地分支处理
            else -> !sameFile(remote, baseRemote)
        }
        val localChanged = baseLocalSha != null && baseLocalSha != local.sha256

        if (baseRemote == null) {
            // 第一次对账：远端有、本地也有，但没有共同基线 → 视为冲突，按时间取新。
            return conflict(remote, local)
        }
        if (!remoteChanged && !localChanged) return SyncPlan(SyncDirection.NONE, SyncReason.IN_SYNC)
        if (remoteChanged && !localChanged) return SyncPlan(SyncDirection.DOWNLOAD, SyncReason.REMOTE_UPDATED)
        if (!remoteChanged && localChanged) return SyncPlan(SyncDirection.UPLOAD, SyncReason.LOCAL_UPDATED)
        return conflict(remote, local)
    }

    private fun conflict(remote: RemoteSnapshot, local: LocalSnapshot): SyncPlan {
        val remoteAt = remote.modifiedAt ?: 0L
        return if (remoteAt > local.changedAt) {
            SyncPlan(SyncDirection.DOWNLOAD, SyncReason.CONFLICT_REMOTE_NEWER, keepLoserCopy = true)
        } else {
            SyncPlan(SyncDirection.UPLOAD, SyncReason.CONFLICT_LOCAL_NEWER, keepLoserCopy = true)
        }
    }

    /** etag 优先；服务器不给 etag 时退化为 lastModified + size。 */
    fun sameFile(a: RemoteSnapshot, b: RemoteSnapshot): Boolean {
        val etagA = a.etag?.takeIf { it.isNotBlank() }
        val etagB = b.etag?.takeIf { it.isNotBlank() }
        if (etagA != null && etagB != null) return etagA == etagB
        return a.modifiedAt == b.modifiedAt && a.sizeBytes == b.sizeBytes
    }
}