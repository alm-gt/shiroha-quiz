package com.yiqiu.shirohaquiz.inbox

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.core.vault.WorkspaceFs
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import com.yiqiu.shirohaquiz.state.QuizRepository
import kotlinx.coroutines.test.runTest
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
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Round 8：工作区 Inbox 的路由、判重与「更新不覆盖」行为。
 *
 * 用内存文件系统跑完整链路（扫描 → 解析 → 落库 → 写 manifest），
 * 不依赖 SAF，因此可以在 JVM 上稳定复现。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class InboxImportTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
        InboxImportLog.clear(context)
    }

    @After
    fun tearDown() {
        QuizRepository.resetForTesting()
    }

    private class MemoryFs : WorkspaceFs {
        private val files = linkedMapOf<String, ByteArray>()
        private val mtimes = mutableMapOf<String, Long>()

        fun put(path: String, content: ByteArray, lastModified: Long) {
            files[path] = content
            mtimes[path] = lastModified
        }

        fun put(path: String, content: String, lastModified: Long) =
            put(path, content.toByteArray(Charsets.UTF_8), lastModified)

        override fun listFiles(dir: String): List<WorkspaceFs.FileEntry> =
            files.keys
                .filter { it.startsWith("$dir/") && it.removePrefix("$dir/").contains('/').not() }
                .map { path ->
                    WorkspaceFs.FileEntry(
                        name = path.substringAfterLast('/'),
                        path = path,
                        lastModified = mtimes[path] ?: 0L,
                        size = files[path]?.size?.toLong() ?: 0L
                    )
                }

        override fun read(path: String): ByteArray? = files[path]

        override fun write(path: String, bytes: ByteArray): Boolean {
            files[path] = bytes
            return true
        }
    }

    private val textQuestion = """
        1. 下列哪一项是正确答案？
        A. 甲
        B. 乙
        C. 丙
        答案：A
    """.trimIndent()

    private fun xlsxBytes(questionText: String): ByteArray {
        val sheet = """
            <worksheet><sheetData>
              <row r="1"><c r="A1" t="inlineStr"><is><t>题型</t></is></c><c r="B1" t="inlineStr"><is><t>题干</t></is></c><c r="C1" t="inlineStr"><is><t>答案</t></is></c></row>
              <row r="2"><c r="A2" t="inlineStr"><is><t>单选题</t></is></c><c r="B2" t="inlineStr"><is><t>$questionText</t></is></c><c r="C2" t="inlineStr"><is><t>A</t></is></c></row>
            </sheetData></worksheet>
        """.trimIndent()
        return ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zip.write(sheet.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }.toByteArray()
    }

    @Test
    fun textFileIsImportedIntoWorkspaceFolderAndDeduplicated() = runTest {
        val fs = MemoryFs()
        fs.put("inbox/第一章.txt", textQuestion, lastModified = 1_000L)

        val first = InboxImporter.runWith(context, fs, now = 1_700_000_000_000L)
        assertEquals(1, first.importedBanks.size)
        assertEquals(1, QuizRepository.banks.size)
        val bank = QuizRepository.banks.first()
        assertEquals("第一章", bank.name)
        assertTrue("应解析出题目", bank.questions.isNotEmpty())

        val folder = QuizRepository.foldersIn(null).firstOrNull { it.name == InboxImporter.FOLDER_NAME }
        assertNotNull("应自动创建「工作区导入」文件夹", folder)
        assertEquals(folder!!.id, bank.folderId)

        val manifestRaw = fs.read(InboxManifest.FILE_NAME)?.toString(Charsets.UTF_8)
        assertNotNull("应写入 manifest", manifestRaw)
        val manifest = InboxManifest.parse(manifestRaw)
        assertEquals(1_000L, manifest["第一章.txt"]?.lastModified)

        // 文件没变 → 第二次冷启动什么都不做
        val second = InboxImporter.runWith(context, fs, now = 1_700_000_100_000L)
        assertTrue(second.isEmpty)
        assertEquals(1, QuizRepository.banks.size)
    }

    @Test
    fun modifiedFileCreatesUpdateBankInsteadOfOverwriting() = runTest {
        val fs = MemoryFs()
        fs.put("inbox/第一章.txt", textQuestion, lastModified = 1_000L)
        InboxImporter.runWith(context, fs, now = 1_700_000_000_000L)

        fs.put(
            "inbox/第一章.txt",
            textQuestion + "\n\n2. 新增的一道题？\nA. 对\nB. 错\n答案：A",
            lastModified = 2_000L
        )
        val outcome = InboxImporter.runWith(context, fs, now = 1_700_100_000_000L)

        assertEquals(1, outcome.importedBanks.size)
        assertEquals("旧题库必须保留", 2, QuizRepository.banks.size)
        val updateBank = QuizRepository.banks.last()
        assertTrue("更新题库带日期后缀：${updateBank.name}", updateBank.name.startsWith("第一章 (更新 "))
        assertEquals(
            "原题库不应被改动",
            1,
            QuizRepository.banks.first().questions.size
        )
    }

    @Test
    fun xlsxGoesThroughOfficeRouteAndPdfIsIgnored() = runTest {
        val fs = MemoryFs()
        fs.put("inbox/表格.xlsx", xlsxBytes("来自表格的题"), lastModified = 5_000L)
        fs.put("inbox/说明书.pdf", "%PDF-1.4 fake".toByteArray(Charsets.UTF_8), lastModified = 5_000L)

        val outcome = InboxImporter.runWith(context, fs, now = 1_700_000_000_000L)

        assertEquals(1, outcome.importedBanks.size)
        val bank = QuizRepository.banks.single()
        assertEquals("表格", bank.name)
        assertTrue(
            "xlsx 应走 Office 路由并解出题干",
            bank.questions.any { it.question.contains("来自表格的题") }
        )
        val manifest = InboxManifest.parse(fs.read(InboxManifest.FILE_NAME)?.toString(Charsets.UTF_8))
        assertTrue("xlsx 应被记录", manifest.containsKey("表格.xlsx"))
        assertFalse("PDF 必须被排除，不进 manifest", manifest.containsKey("说明书.pdf"))
    }

    @Test
    fun brokenOfficeFileIsLoggedWithoutCrashingOrRetryingForever() = runTest {
        val fs = MemoryFs()
        fs.put("inbox/坏表.xlsx", "this is not a zip".toByteArray(Charsets.UTF_8), lastModified = 9_000L)

        val outcome = InboxImporter.runWith(context, fs, now = 1_700_000_000_000L)

        assertTrue("坏文件不应产出题库", outcome.importedBanks.isEmpty())
        assertEquals(1, outcome.failures.size)
        assertTrue("题库列表不受影响", QuizRepository.banks.isEmpty())

        val log = InboxImportLog.entries(context)
        assertTrue(log.isNotEmpty())
        assertFalse(log.first().ok)
        assertTrue(log.first().fileName == "坏表.xlsx")
    }
}