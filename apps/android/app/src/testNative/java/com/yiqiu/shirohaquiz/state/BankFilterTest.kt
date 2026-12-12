package com.yiqiu.shirohaquiz.state

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 9：收藏夹 / 错题本的题库筛选。
 *
 * 覆盖三件事：过滤口径（null = 全部）、每库计数、偏好持久化与「题库已删除」的回退。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BankFilterTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private data class Entry(val bankId: String, val id: String)

    private val entries = listOf(
        Entry("b1", "1"), Entry("b1", "2"), Entry("b2", "3"), Entry("b3", "4")
    )

    @Before
    fun setUp() {
        BankFilterPreferences.setFavoriteBankId(context, null)
        BankFilterPreferences.setWrongBookBankId(context, null)
    }

    @Test
    fun nullBankMeansAll() {
        assertEquals(4, BankFiltering.byBank(entries, null) { it.bankId }.size)
    }

    @Test
    fun selectedBankFiltersPrecisely() {
        val math = BankFiltering.byBank(entries, "b1") { it.bankId }
        assertEquals(listOf("1", "2"), math.map { it.id })
        assertEquals(0, BankFiltering.byBank(entries, "gone") { it.bankId }.size)
    }

    @Test
    fun countsPerBankMatchEntries() {
        val counts = BankFiltering.countsByBank(entries) { it.bankId }
        assertEquals(2, counts["b1"])
        assertEquals(1, counts["b2"])
        assertNull(counts["gone"])
    }

    @Test
    fun deletedBankFallsBackToAll() {
        assertEquals("b2", BankFiltering.sanitize("b2", listOf("b1", "b2")))
        assertNull("题库已删除必须回退到全部", BankFiltering.sanitize("b9", listOf("b1", "b2")))
    }

    @Test
    fun preferenceSurvivesReRead() {
        BankFilterPreferences.setFavoriteBankId(context, "b2")
        assertEquals("b2", BankFilterPreferences.favoriteBankId(context))

        BankFilterPreferences.setWrongBookBankId(context, "b3")
        assertEquals("b3", BankFilterPreferences.wrongBookBankId(context))

        // 写入 null = 清除，代表「全部题库」
        BankFilterPreferences.setFavoriteBankId(context, null)
        assertNull(BankFilterPreferences.favoriteBankId(context))
        assertEquals("错题本偏好不受收藏夹影响", "b3", BankFilterPreferences.wrongBookBankId(context))
    }
}
