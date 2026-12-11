package com.yiqiu.shirohaquiz.sync.webdav.sync

import com.yiqiu.shirohaquiz.core.store.ReviewLogEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 清单与复习日志的序列化必须可逆，且坏数据不能把同步卡死。 */
@RunWith(RobolectricTestRunner::class)
class SyncManifestCodecTest {

    @Test
    fun `清单编码后能原样解回`() {
        val manifest = SyncManifest(
            remote = mapOf(
                "shiroha-quiz-backup-sync.json" to RemoteSnapshot("shiroha-quiz-backup-sync.json", "\"abc\"", 128, 1_000L)
            ),
            baseRemote = RemoteSnapshot("shiroha-quiz-backup-sync.json", "\"abc\"", 128, 1_000L),
            baseLocalSha = "deadbeef",
            localChangedAt = 999L,
            localPendingSha = "deadbeef",
            lastSyncAt = 1_234L
        )
        val decoded = SyncManifestCodec.decode(SyncManifestCodec.encode(manifest))
        assertEquals(manifest.baseLocalSha, decoded.baseLocalSha)
        assertEquals(manifest.lastSyncAt, decoded.lastSyncAt)
        assertEquals(manifest.localChangedAt, decoded.localChangedAt)
        assertEquals("\"abc\"", decoded.baseRemote?.etag)
        assertEquals(128L, decoded.baseRemote?.sizeBytes)
        assertEquals(1, decoded.remote.size)
    }

    @Test
    fun `空串与坏 JSON 都退化为空清单`() {
        assertEquals(SyncManifest(), SyncManifestCodec.decode(null))
        assertEquals(SyncManifest(), SyncManifestCodec.decode(""))
        assertEquals(SyncManifest(), SyncManifestCodec.decode("{not json"))
    }

    @Test
    fun `复习日志往返保留字段并按去重键合并`() {
        val local = listOf(log("q1", 100L, 3), log("q2", 200L, 2))
        val remote = listOf(log("q1", 100L, 3), log("q3", 300L, 4))
        val decoded = ReviewLogMerger.decode(ReviewLogMerger.encode(local))
        assertEquals(2, decoded.size)

        val added = ReviewLogMerger.merge(local, remote)
        assertEquals(1, added.size)
        assertEquals("q3", added.single().questionId)
        assertEquals(0L, added.single().id)
    }

    @Test
    fun `复习日志缺字段时被丢弃而不是抛异常`() {
        val raw = """{"kind":"shiroha_quiz_review_log","logs":[{"bankId":"b","questionId":"q"},{"bankId":"b","questionId":"q2","rating":9,"reviewTime":1}]}"""
        assertTrue(ReviewLogMerger.decode(raw).isEmpty())
        assertTrue(ReviewLogMerger.decode("garbage").isEmpty())
    }

    @Test
    fun `冲突文件名带时间戳且远端名保持备份前缀`() {
        val local = SyncConflictNames.localName(0L)
        val remote = SyncConflictNames.remoteName(0L)
        assertTrue(local.startsWith("backup.conflict-") && local.endsWith(".json"))
        assertTrue(remote.startsWith("shiroha-quiz-backup-") && remote.contains("conflict") && remote.endsWith(".json"))
        assertNull(local.removePrefix("backup.conflict-").removeSuffix(".json").takeIf { it.length != 15 })
    }

    private fun log(questionId: String, time: Long, rating: Int) = ReviewLogEntity(
        id = 0L,
        bankId = "bank",
        questionId = questionId,
        rating = rating,
        reviewTime = time,
        durationMs = 1_500L,
        intervalDays = 2.5,
        stabilityBefore = 1.0,
        stabilityAfter = 3.0
    )
}