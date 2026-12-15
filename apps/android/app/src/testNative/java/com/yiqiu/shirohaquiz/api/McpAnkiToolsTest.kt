package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.anki.AnkiExporter
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.core.vault.WorkspaceFs
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import com.yiqiu.shirohaquiz.state.QuizRepository
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Round 12：MCP 的 Anki 工具。dryRun 必须真的不落库，导出必须给出可用的路径。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpAnkiToolsTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private class MemoryFs : WorkspaceFs {
        val files = linkedMapOf<String, ByteArray>()
        override fun listFiles(dir: String): List<WorkspaceFs.FileEntry> =
            files.keys.filter { it.startsWith("$dir/") && !it.removePrefix("$dir/").contains('/') }
                .map { WorkspaceFs.FileEntry(it.substringAfterLast('/'), it, 0L, files[it]?.size?.toLong() ?: 0L) }

        override fun read(path: String): ByteArray? = files[path]
        override fun write(path: String, bytes: ByteArray): Boolean {
            files[path] = bytes
            return true
        }
    }

    private lateinit var fs: MemoryFs

    @Before
    fun setUp() {
        QuizRepository.resetForTesting()
        RoomStore.install(ShirohaDatabase.build(context, inMemory = true))
        RoomStore.clearAsync()
        RoomStore.awaitIdle()
        QuizRepository.init(context)
        fs = MemoryFs()
        VaultWorkspace.testFs = fs
        fs.write(
            "inbox/deck.apkg",
            AnkiExporter.export(
                com.yiqiu.shirohaquiz.state.QuizBank(
                    id = "b0",
                    name = "MCP 卡组",
                    questions = listOf(
                        Question(type = QuestionType.SHORT, question = "题干 A", answer = listOf("A"), analysis = "解析 A"),
                        Question(type = QuestionType.SHORT, question = "题干 B", answer = listOf("B"), analysis = "解析 B")
                    )
                ),
                File.createTempFile("seed", ".apkg").also { it.deleteOnExit() },
                deckName = "MCP 卡组"
            ).file.readBytes()
        )
    }

    @After
    fun tearDown() {
        VaultWorkspace.testFs = null
        QuizRepository.resetForTesting()
        RoomStore.install(null)
    }

    @Test
    fun importDryRunPreviewsWithoutCreatingBank() {
        val before = QuizRepository.banks.size
        val reply = McpToolActions.importAnkiDeck(context, JSONObject().put("path", "inbox/deck.apkg"))
        assertEquals(before, QuizRepository.banks.size)
        assertTrue(reply.getBoolean("dryRun"))
        assertEquals(2, reply.getInt("questionCount"))
        assertTrue(reply.has("hint"))
    }

    @Test
    fun importWithDryRunFalseCreatesBank() {
        val reply = McpToolActions.importAnkiDeck(
            context,
            JSONObject().put("path", "inbox/deck.apkg").put("dryRun", false)
        )
        assertTrue(reply.getBoolean("success"))
        assertEquals(2, reply.getInt("imported"))
        val bank = QuizRepository.banks.firstOrNull { it.name == "MCP 卡组" }
        assertTrue(bank != null && bank.questions.size == 2)
    }

    @Test
    fun importRejectsTraversalAndWrongExtension() {
        listOf("../deck.apkg", "inbox/../deck.apkg", "plugins/deck.apkg").forEach { path ->
            val error = runCatching {
                McpToolActions.importAnkiDeck(context, JSONObject().put("path", path))
            }.exceptionOrNull()
            assertTrue("应拒绝 $path", error is ApiException)
        }
        val wrongExt = runCatching {
            McpToolActions.importAnkiDeck(context, JSONObject().put("path", "inbox/deck.pdf"))
        }.exceptionOrNull()
        assertTrue(wrongExt is IllegalArgumentException || wrongExt is ApiException)
    }

    @Test
    fun exportWritesApkgIntoWorkspaceInbox() {
        QuizRepository.importBank(
            context, "导出库",
            listOf(Question(type = QuestionType.SHORT, question = "题", answer = listOf("答"), analysis = "解析"))
        )
        val bankId = QuizRepository.banks.first { it.name == "导出库" }.id
        val reply = McpToolActions.exportAnkiDeck(
            context,
            JSONObject().put("bankId", bankId).put("includeMedia", false)
        )
        assertTrue(reply.getBoolean("success"))
        val path = reply.getString("filePath")
        assertTrue(path.startsWith("inbox/") && path.endsWith(".apkg"))
        assertTrue(fs.files.containsKey(path))
        assertTrue(reply.getLong("sizeBytes") > 0)
        assertFalse(reply.getString("filePath").contains(".."))
    }

    @Test
    fun exportEmptyBankIsRejected() {
        val bank = com.yiqiu.shirohaquiz.state.QuizBank(id = "empty", name = "空", questions = emptyList())
        QuizRepository.banks.add(bank)
        val error = runCatching {
            McpToolActions.exportAnkiDeck(context, JSONObject().put("bankId", "empty"))
        }.exceptionOrNull()
        assertEquals("empty_bank", (error as ApiException).error)
    }
}
