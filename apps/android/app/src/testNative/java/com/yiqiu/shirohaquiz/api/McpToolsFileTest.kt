package com.yiqiu.shirohaquiz.api

import android.content.Context
import com.yiqiu.shirohaquiz.core.store.RoomStore
import com.yiqiu.shirohaquiz.core.store.ShirohaDatabase
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.core.vault.WorkspaceFs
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

/**
 * Round 11 批次 3：工作区文件工具。
 *
 * 安全边界比功能更重要：路径穿越、越权扩展名、无工作区、超大文件都必须被挡住。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class McpToolsFileTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private class MemoryFs : WorkspaceFs {
        val files = linkedMapOf<String, ByteArray>()

        override fun listFiles(dir: String): List<WorkspaceFs.FileEntry> =
            files.keys
                .filter { it.startsWith("$dir/") && !it.removePrefix("$dir/").contains('/') }
                .map {
                    WorkspaceFs.FileEntry(
                        name = it.substringAfterLast('/'),
                        path = it,
                        lastModified = 1_700_000_000_000L,
                        size = files[it]?.size?.toLong() ?: 0L
                    )
                }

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
    }

    @After
    fun tearDown() {
        VaultWorkspace.testFs = null
        QuizRepository.resetForTesting()
        RoomStore.install(null)
    }

    @Test
    fun listWorkspaceFilesShowsInbox() {
        fs.write("inbox/数学.md", "# 数学".toByteArray())
        fs.write("inbox/生词.csv", "a,b".toByteArray())
        fs.write("plugins/combo.js", "// x".toByteArray())

        val reply = McpToolActions.listWorkspaceFiles(context, JSONObject())
        assertEquals("inbox", reply.getString("dir"))
        assertEquals(2, reply.getInt("count"))
        assertEquals("数学.md", reply.getJSONArray("files").getJSONObject(0).getString("name"))

        val plugins = McpToolActions.listWorkspaceFiles(context, JSONObject().put("dir", "plugins"))
        assertEquals(1, plugins.getInt("count"))
    }

    @Test
    fun readTruncatesFilesAbove64Kb() {
        val big = "题".repeat(30_000) // UTF-8 下 3 字节/字 ≈ 90 KB
        fs.write("inbox/大文件.md", big.toByteArray())
        val reply = McpToolActions.readWorkspaceFile(
            context,
            JSONObject().put("path", "inbox/大文件.md")
        )
        assertTrue(reply.getBoolean("truncated"))
        assertTrue(reply.getInt("size") > McpToolActions.MAX_FILE_READ_BYTES)
        assertTrue(
            "截断后的内容不得超过上限",
            reply.getString("content").toByteArray().size <= McpToolActions.MAX_FILE_READ_BYTES
        )
        assertTrue(reply.has("hint"))
    }

    @Test
    fun readSmallFileIsIntact() {
        fs.write("inbox/小.md", "极限的定义".toByteArray())
        val reply = McpToolActions.readWorkspaceFile(context, JSONObject().put("path", "inbox/小.md"))
        assertFalse(reply.getBoolean("truncated"))
        assertEquals("极限的定义", reply.getString("content"))
    }

    @Test
    fun pathTraversalIsRejected() {
        listOf("../secret.md", "inbox/../secret.md", "/etc/passwd", "other/x.md").forEach { path ->
            val error = runCatching {
                McpToolActions.readWorkspaceFile(context, JSONObject().put("path", path))
            }.exceptionOrNull()
            assertTrue("必须拒绝 $path", error is ApiException)
        }
    }

    @Test
    fun writeNeedsConfirmThenLands() {
        val pending = McpToolActions.writeWorkspaceFile(
            context,
            JSONObject().put("path", "inbox/笔记.md").put("content", "# 笔记")
        )
        assertTrue(pending.getBoolean("needConfirm"))
        assertTrue(fs.files.isEmpty())

        val done = McpToolActions.writeWorkspaceFile(
            context,
            JSONObject().put("path", "inbox/笔记.md").put("content", "# 笔记").put("confirm", true)
        )
        assertTrue(done.getBoolean("success"))
        assertEquals("# 笔记", String(fs.files.getValue("inbox/笔记.md")))
    }

    @Test
    fun writeEnforcesExtensionByDirectory() {
        val pluginError = runCatching {
            McpToolActions.writeWorkspaceFile(
                context,
                JSONObject().put("path", "plugins/bad.md").put("content", "x").put("confirm", true)
            )
        }.exceptionOrNull()
        assertEquals("invalid_extension", (pluginError as ApiException).error)

        val inboxError = runCatching {
            McpToolActions.writeWorkspaceFile(
                context,
                JSONObject().put("path", "inbox/bad.js").put("content", "x").put("confirm", true)
            )
        }.exceptionOrNull()
        assertEquals("invalid_extension", (inboxError as ApiException).error)
    }

    @Test
    fun missingWorkspaceFallsBackToError() {
        VaultWorkspace.testFs = null
        val error = runCatching {
            McpToolActions.listWorkspaceFiles(context, JSONObject())
        }.exceptionOrNull()
        assertEquals("no_workspace", (error as ApiException).error)
    }
}