package com.yiqiu.shirohaquiz.state

import android.content.Context
import com.yiqiu.shirohaquiz.importer.model.Option
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 验证「换机 / 恢复备份后记忆曲线不清零」这一高危路径：
 * 备份 JSON 必须带上 fsrsStates 与 folders，导入后原样还原。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FsrsBackupRoundTripTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
    }

    @After
    fun tearDown() {
        QuizRepository.resetForTesting()
    }

    private fun normalizeBankIds(json: String): String = json.replace(Regex("\"[^\"]*::"), "\"::")

    private fun seedBankWithWrongAnswer(): QuizBank {
        val questions = (1..2).map { index ->
            Question(
                id = "q$index",
                number = index.toString(),
                type = QuestionType.SINGLE,
                question = "备份测试题 $index",
                options = listOf(Option("A", "甲"), Option("B", "乙")),
                answer = listOf("A")
            )
        }
        QuizRepository.importBank(context, "备份测试库", questions)
        val bank = QuizRepository.activeBank()!!
        assertTrue(
            QuizRepository.startPracticeSession(
                questionCount = 2,
                allowedTypes = setOf(QuestionType.SINGLE),
                randomize = false
            )
        )
        // 故意选 B 判错，触发错题收录 + FSRS Again 调度。
        QuizRepository.toggleAnswer("B", multiple = false)
        assertNotNull(QuizRepository.submitPracticeQuestion())
        return bank
    }

    @Test
    fun `fsrs state and folder tree survive a full backup round trip`() {
        val bank = seedBankWithWrongAnswer()
        val folderId = QuizRepository.createFolder(context, "公考", null)
        assertNotNull("文件夹应创建成功", folderId)
        QuizRepository.moveBankToFolder(context, bank.id, folderId)

        val fsrsBefore = QuizRepository.fsrsStatesJson()
        assertTrue("答错后应有 FSRS 状态", fsrsBefore.length > 2)
        assertTrue("FSRS 状态应按 bankId::questionId 建键", fsrsBefore.contains(bank.id))

        val backupJson = QuizRepository.exportFullBackupJson()
        assertTrue("备份 JSON 应包含 fsrsStates 字段", backupJson.contains("fsrsStates"))
        assertTrue("备份 JSON 应包含 folders 字段", backupJson.contains("folders"))
        assertTrue("备份 JSON 应包含文件夹名，实际 folders=${QuizRepository.folders.map { it.name }}", backupJson.contains("公考"))
        // 恢复走 ZIP 全量还原路径（App 里「导入题库」实际产出的也是 ZIP）。
        val backup = QuizRepository.exportFullBackupZip()

        // 模拟换机：清空本地偏好与内存后重新恢复。
        context.getSharedPreferences("shiroha_quiz_native", Context.MODE_PRIVATE).edit().clear().commit()
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertTrue("清空偏好后内存中不应残留题库", QuizRepository.banks.isEmpty())

        val importResult = QuizRepository.importBackupBytes(context, "shiroha_full_backup.zip", backup)
        assertFalse("导入应成功，实际返回：$importResult", importResult.contains("失败"))

        // 导入会给题库重新分配 id，所以比较时把 bankId 前缀抹掉，只比对记忆参数本体。
        assertEquals("FSRS 记忆参数应与备份前完全一致", normalizeBankIds(fsrsBefore), normalizeBankIds(QuizRepository.fsrsStatesJson()))
        val restoredFolder = QuizRepository.folders.singleOrNull { it.name == "公考" }
        assertNotNull("文件夹应随备份还原，实际 folders=${QuizRepository.folders.map { it.name to it.parentId }}", restoredFolder)
        assertEquals("题库应回到原文件夹", restoredFolder!!.id, QuizRepository.banks.first().folderId)

        // 再走一次「重启读取」，确认恢复结果已落盘而不是只在内存里。
        QuizRepository.resetForTesting()
        QuizRepository.init(context)
        assertEquals("重启后 FSRS 状态仍应一致", normalizeBankIds(fsrsBefore), normalizeBankIds(QuizRepository.fsrsStatesJson()))
    }

    @Test
    fun `legacy backup without fsrs field keeps current memory curve`() {
        seedBankWithWrongAnswer()
        val fsrsBefore = QuizRepository.fsrsStatesJson()

        // 手工去掉新字段，模拟旧版本导出的备份。
        val root = org.json.JSONObject(QuizRepository.exportFullBackupJson())
        assertTrue(root.remove("fsrsStates") != null)
        root.remove("folders")
        val legacy = root.toString()
        assertFalse("构造的旧备份不应包含 fsrsStates", legacy.contains("\"fsrsStates\""))

        QuizRepository.importBackupJson(context, legacy)

        assertEquals("旧备份不应清空已有 FSRS 状态", fsrsBefore, QuizRepository.fsrsStatesJson())
    }

    @Test
    fun `folder ops keep tree consistent`() {
        val parent = QuizRepository.createFolder(context, "行测", null)!!
        val child = QuizRepository.createFolder(context, "数量关系", parent)!!
        assertEquals(listOf("行测"), QuizRepository.foldersIn(null).map { it.name })
        assertEquals(listOf("数量关系"), QuizRepository.foldersIn(parent).map { it.name })
        assertEquals(listOf("行测", "数量关系"), QuizRepository.folderPath(child).map { it.name })

        // 删除父目录时子目录上提到根目录，不允许出现孤儿节点。
        QuizRepository.deleteFolder(context, parent)
        assertEquals(1, QuizRepository.folders.size)
        assertEquals("数量关系", QuizRepository.folders.single().name)
        assertNull(QuizRepository.folders.single().parentId)
        assertEquals(listOf("数量关系"), QuizRepository.foldersIn(null).map { it.name })
    }
}