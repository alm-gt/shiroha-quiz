package com.yiqiu.shirohaquiz.core.store

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 12：渲染缓存容量治理。
 *
 * 之前 L2 只有「按 updatedAt 取最近 N 条灌进内存」的读侧限流，写侧完全无上限：
 * 用半年之后 `rendered_html` 会有几万行。这里验证两条线：条目数与总字节，
 * 以及「淘汰的是最老的、留下的是最新的」——反了就等于把热数据删了。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RenderedHtmlLruTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
    }

    @After
    fun tearDown() {
        RoomStore.install(null)
    }

    @Test
    fun entryCountIsCappedAndOldestGoesFirst() {
        val limit = RoomStore.MAX_RENDERED_HTML_ENTRIES
        val overflow = 50
        repeat(limit + overflow) { index ->
            RoomStore.saveRenderedHtml("hash-$index", "<p>$index</p>", updatedAt = index.toLong())
        }
        RoomStore.awaitIdle()

        assertEquals(limit, RoomStore.renderedHtmlCount())
        assertNull("最老的应当被淘汰", RoomStore.renderedHtml("hash-0"))
        assertNull(RoomStore.renderedHtml("hash-${overflow - 1}"))
        assertEquals("<p>$overflow</p>", RoomStore.renderedHtml("hash-$overflow"))
        assertEquals("<p>${limit + overflow - 1}</p>", RoomStore.renderedHtml("hash-${limit + overflow - 1}"))
    }

    @Test
    fun byteBudgetEvictsOldestWhenHtmlIsLarge() {
        // 每条约 1MB，6 条就会越过 5MB 上限
        val chunk = "x".repeat(1024 * 1024)
        repeat(6) { index ->
            RoomStore.saveRenderedHtml("big-$index", chunk, updatedAt = index.toLong())
        }
        RoomStore.awaitIdle()

        assertTrue("总字节数必须回到上限内", RoomStore.renderedHtmlCount() <= 5)
        assertTrue(RoomStore.renderedHtmlCount() >= 4)
        assertNull(RoomStore.renderedHtml("big-0"))
        assertEquals(chunk, RoomStore.renderedHtml("big-5"))
    }

    @Test
    fun textChangeStillInvalidatesByHash() {
        RoomStore.saveRenderedHtml("hash-a", "<p>a</p>")
        RoomStore.awaitIdle()
        RoomStore.deleteRenderedHtml("hash-a")
        RoomStore.awaitIdle()
        assertNull(RoomStore.renderedHtml("hash-a"))
    }
}
