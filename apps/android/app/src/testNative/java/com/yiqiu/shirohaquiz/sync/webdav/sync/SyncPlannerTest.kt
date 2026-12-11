package com.yiqiu.shirohaquiz.sync.webdav.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 差分对账是纯函数，这里把「谁变了」的组合穷举一遍。 */
class SyncPlannerTest {

    private val remoteBase = RemoteSnapshot("shiroha-quiz-backup-sync.json", etag = "\"v1\"", sizeBytes = 100, modifiedAt = 1_000L)
    private val remoteNewer = RemoteSnapshot("shiroha-quiz-backup-sync.json", etag = "\"v2\"", sizeBytes = 120, modifiedAt = 2_000L)
    private val localBase = LocalSnapshot("shiroha-quiz-backup-sync.json", sha256 = "aaa", sizeBytes = 100, changedAt = 900L)
    private val localChanged = LocalSnapshot("shiroha-quiz-backup-sync.json", sha256 = "bbb", sizeBytes = 130, changedAt = 3_000L)

    @Test
    fun `两边都空时不做任何事`() {
        val plan = SyncPlanner.plan(null, null, null, null)
        assertEquals(SyncDirection.NONE, plan.direction)
        assertEquals(SyncReason.EMPTY, plan.reason)
    }

    @Test
    fun `只有远端有内容时下载`() {
        val plan = SyncPlanner.plan(remoteBase, null, null, null)
        assertEquals(SyncDirection.DOWNLOAD, plan.direction)
        assertEquals(SyncReason.REMOTE_ONLY, plan.reason)
        assertFalse(plan.keepLoserCopy)
    }

    @Test
    fun `只有本地有内容时上传`() {
        val plan = SyncPlanner.plan(null, localBase, null, null)
        assertEquals(SyncDirection.UPLOAD, plan.direction)
        assertEquals(SyncReason.LOCAL_ONLY, plan.reason)
    }

    @Test
    fun `远端 etag 变了就下载`() {
        val plan = SyncPlanner.plan(remoteNewer, localBase, remoteBase, "aaa")
        assertEquals(SyncDirection.DOWNLOAD, plan.direction)
        assertEquals(SyncReason.REMOTE_UPDATED, plan.reason)
        assertFalse(plan.keepLoserCopy)
    }

    @Test
    fun `只有本地指纹变了就上传`() {
        val plan = SyncPlanner.plan(remoteBase, localChanged, remoteBase, "aaa")
        assertEquals(SyncDirection.UPLOAD, plan.direction)
        assertEquals(SyncReason.LOCAL_UPDATED, plan.reason)
    }

    @Test
    fun `两边都没变就跳过`() {
        val plan = SyncPlanner.plan(remoteBase, localBase, remoteBase, "aaa")
        assertEquals(SyncDirection.NONE, plan.direction)
        assertEquals(SyncReason.IN_SYNC, plan.reason)
    }

    @Test
    fun `两边都变时远端较新则下载并留档`() {
        val plan = SyncPlanner.plan(remoteNewer, localChanged.copy(changedAt = 1_500L), remoteBase, "aaa")
        assertEquals(SyncDirection.DOWNLOAD, plan.direction)
        assertEquals(SyncReason.CONFLICT_REMOTE_NEWER, plan.reason)
        assertTrue(plan.keepLoserCopy)
    }

    @Test
    fun `两边都变时本地较新则上传并留档`() {
        val plan = SyncPlanner.plan(remoteNewer, localChanged, remoteBase, "aaa")
        assertEquals(SyncDirection.UPLOAD, plan.direction)
        assertEquals(SyncReason.CONFLICT_LOCAL_NEWER, plan.reason)
        assertTrue(plan.keepLoserCopy)
    }

    @Test
    fun `没有基线时按修改时间取新`() {
        val plan = SyncPlanner.plan(remoteBase, localChanged, null, null)
        assertEquals(SyncDirection.UPLOAD, plan.direction)
        assertTrue(plan.keepLoserCopy)
    }

    @Test
    fun `缺 etag 时退化为时间加大小比较`() {
        val a = RemoteSnapshot("x", etag = null, sizeBytes = 10, modifiedAt = 5L)
        val b = RemoteSnapshot("x", etag = null, sizeBytes = 10, modifiedAt = 5L)
        assertTrue(SyncPlanner.sameFile(a, b))
        assertFalse(SyncPlanner.sameFile(a, b.copy(sizeBytes = 11)))
    }
}