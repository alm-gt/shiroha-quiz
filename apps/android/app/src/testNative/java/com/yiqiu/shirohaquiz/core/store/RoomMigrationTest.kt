package com.yiqiu.shirohaquiz.core.store

import android.content.Context
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import com.yiqiu.shirohaquiz.state.QuizRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 4 数据层回归：
 * 1. 旧版本（只有 SharedPreferences JSON）升级后，题库 / 文件夹 / 记忆状态必须原样进入 Room；
 * 2. 每次判定答案都要往 review_log 追加一条记录，且 old/new 状态都能读回。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RoomMigrationTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private val prefs get() = context.getSharedPreferences("shiroha_quiz_native", Context.MODE_PRIVATE)

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
    }

    @After
    fun tearDown() {
        QuizRepository.resetForTesting()
    }

    private fun questions(count: Int): List<Question> = (1..count).map { index ->
        Question(
            id = "q$index",
            number = index.toString(),
            type = QuestionType.SINGLE,
            question = "迁移测试题 $index",
            options = listOf(Option("A", "甲"), Option("B", "乙"), Option("C", "丙")),
            answer = listOf("A")
        )
    }

    /** 造一份「旧架构」数据：只写 SharedPreferences，并产出一条 FSRS 状态。 */
    private fun seedLegacyData(): String {
        QuizRepository.importBank(context, "迁移题库", questions(3))
        val bank = requireNotNull(QuizRepository.activeBank()) { "题库应导入成功" }
        val folderId = requireNotNull(QuizRepository.createFolder(context, "公考", null)) { "文件夹应创建成功" }
        QuizRepository.moveBankToFolder(context, bank.id, folderId)

        assertTrue(
            QuizRepository.startPracticeSession(
                questionCount = 3,
                allowedTypes = setOf(QuestionType.SINGLE),
                randomize = false
            )
        )
        // 故意答错，触发 FSRS Again 调度，留下 fsrsStates 与一条 review_log
        QuizRepository.toggleAnswer("B", multiple = false)
        assertNotNull(QuizRepository.submitPracticeQuestion())
        // Room 镜像是异步的：先等它写空，基线计数才稳定（否则整包并发跑时会出现假失败）。
        assertTrue("种子数据应完成镜像落库", RoomStore.awaitIdle())
        return bank.id
    }

    @Test
    fun `legacy prefs data is fully migrated into room`() {
        val bankId = seedLegacyData()
        val legacyCounts = QuizRepository.roomCounts()
        assertTrue("内存镜像应先落库", legacyCounts.banks >= 1)

        // 模拟升级：内存清空、旧 Room 库丢弃，只剩 SharedPreferences
        QuizRepository.resetForTesting()
        prefs.edit().remove("room_migration_done_v1").apply()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))

        QuizRepository.init(context)
        assertTrue("迁移队列应在超时前排空", RoomStore.awaitIdle())

        val counts = QuizRepository.roomCounts()
        assertEquals("题库数量必须零丢失", legacyCounts.banks, counts.banks)
        assertEquals("文件夹数量必须零丢失", legacyCounts.folders, counts.folders)
        assertEquals("题目数量必须零丢失", legacyCounts.questions, counts.questions)
        assertEquals("FSRS 状态数量必须零丢失", legacyCounts.fsrsStates, counts.fsrsStates)

        // 迁移后必须能按 id 查回原题库，且题目挂在正确的 bank 上
        assertNotNull(QuizRepository.activeBank())
        assertEquals(bankId, QuizRepository.activeBank()?.id)
        assertTrue("迁移成功后应留下标记", prefs.getBoolean("room_migration_done_v1", false))
        assertFalse("迁移不应留下错误", (QuizRepository.roomMigrationReport ?: "").startsWith("迁移失败"))
    }

    @Test
    fun `every rating appends one review log row`() {
        seedLegacyData()
        RoomStore.awaitIdle()
        val afterFirst = RoomStore.reviewLogCount()
        assertTrue("判定一次答案后应至少有一条日志", afterFirst >= 1)

        QuizRepository.toggleAnswer("A", multiple = false)
        assertNotNull(QuizRepository.submitPracticeQuestion())
        RoomStore.awaitIdle()

        assertEquals("每判定一题只追加一条日志", afterFirst + 1, RoomStore.reviewLogCount())
        val latest = RoomStore.reviewLogs(limit = 1).firstOrNull()
        assertNotNull("应能读回最新一条日志", latest)
        assertTrue("评分应在 1..4", latest!!.rating in 1..4)
        assertTrue("题目 id 不应为空", latest.questionId.isNotBlank())
        assertTrue("时间戳应为正", latest.reviewTime > 0L)
    }
}