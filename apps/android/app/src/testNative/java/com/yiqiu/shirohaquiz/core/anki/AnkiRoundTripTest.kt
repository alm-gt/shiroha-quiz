package com.yiqiu.shirohaquiz.core.anki

import android.content.Context
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.model.QuestionImage
import com.yiqiu.shirohaquiz.importer.model.QuestionType
import com.yiqiu.shirohaquiz.security.TestKeystoreRule
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Round 12：Anki 往返。
 *
 * 唯一值得信任的验证方式是「导出 → 再导入 → 逐步比对」：只用第三方样例卡组测导入，
 * 无法证明我们写出的包真的符合 Anki schema；只测导出，也无法证明读得回来。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnkiRoundTripTest {

    @get:Rule
    val keystore = TestKeystoreRule()

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val tempFiles = mutableListOf<File>()

    @After
    fun tearDown() {
        tempFiles.forEach { it.deleteRecursively() }
    }

    private fun newTempDir(prefix: String): File =
        File.createTempFile(prefix, "").let {
            it.delete()
            File(it.absolutePath + "_dir").apply { mkdirs() }.also { dir -> tempFiles += dir }
        }

    private fun sampleQuestions(imageFile: File?): List<Question> = listOf(
        Question(
            type = QuestionType.SINGLE,
            question = "求 \$\\frac{1}{2}\$ 的值",
            options = emptyList(),
            answer = listOf("A"),
            analysis = "解析：\$\\frac{1}{2}\$ 就是一半"
        ),
        Question(
            type = QuestionType.SHORT,
            question = "极限的定义是什么？",
            answer = listOf("ε-δ 语言"),
            analysis = "对任意 ε>0 存在 δ>0"
        ),
        Question(
            type = QuestionType.SHORT,
            question = "如图所示，写出结论",
            answer = listOf("结论"),
            analysis = if (imageFile != null) "配图：![](${AnkiHtml.fileUri(imageFile.absolutePath)})" else "无图",
            images = if (imageFile != null) {
                listOf(QuestionImage(localPath = imageFile.absolutePath, sourceName = imageFile.name))
            } else {
                emptyList()
            }
        )
    )

    @Test
    fun exportThenImportKeepsQuestionsFieldsAndMedia() {
        val bank = com.yiqiu.shirohaquiz.state.QuizBank(id = "b1", name = "极限卡组", questions = sampleQuestions(null))
        val apkg = File(newTempDir("anki_out"), "deck.apkg")

        val exported = AnkiExporter.export(bank, apkg, deckName = "极限卡组", includeMedia = true)
        assertEquals(3, exported.questionCount)
        assertTrue(apkg.isFile && apkg.length() > 0)

        val preview = AnkiImporter.preview(context, apkg, newTempDir("anki_in"))
        assertEquals(3, preview.questionCount)
        assertTrue(preview.questions[0].question.contains("\\frac{1}{2}"))
        assertTrue(preview.questions[0].question.contains("$"))
        assertEquals("解析：", preview.questions[0].analysis.substring(0, 3).trim())
    }

    @Test
    fun mediaSurvivesRoundTripWithLocalUri() {
        val imageFile = File(newTempDir("anki_media_src"), "示意图 1.png")
        imageFile.writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))
        val bank = com.yiqiu.shirohaquiz.state.QuizBank(id = "b2", name = "带图卡组", questions = sampleQuestions(imageFile))
        val apkg = File(newTempDir("anki_out2"), "with-media.apkg")

        val exported = AnkiExporter.export(bank, apkg, deckName = "带图卡组", includeMedia = true)
        assertEquals(1, exported.mediaCount)

        val preview = AnkiImporter.preview(context, apkg, newTempDir("anki_in2"))
        assertEquals(1, preview.mediaCount)
        val imported = preview.questions.last()
        assertTrue("图片应被重写成可访问的本地 URI", imported.analysis.contains("![]("))
        assertTrue(imported.images.size == 1)
        assertTrue(File(imported.images.first().localPath).isFile)
        assertEquals("示意图 1.png", imported.images.first().sourceName)
    }

    @Test
    fun exportWithoutMediaDropsImageReferences() {
        val imageFile = File(newTempDir("anki_media_src2"), "图.png")
        imageFile.writeBytes(byteArrayOf(1, 2, 3))
        val bank = com.yiqiu.shirohaquiz.state.QuizBank(id = "b3", name = "无图导出", questions = sampleQuestions(imageFile))
        val apkg = File(newTempDir("anki_out3"), "no-media.apkg")
        val exported = AnkiExporter.export(bank, apkg, deckName = "无图导出", includeMedia = false)
        assertEquals(0, exported.mediaCount)

        val preview = AnkiImporter.preview(context, apkg, newTempDir("anki_in3"))
        assertEquals(3, preview.questionCount)
        assertEquals(0, preview.mediaCount)
        assertFalse(preview.questions.last().analysis.contains("![]"))
    }

    @Test
    fun corruptApkgFailsWithReadableErrorInsteadOfCrash() {
        val broken = File(newTempDir("anki_broken"), "broken.apkg")
        broken.writeText("这不是 zip")
        val error = runCatching { AnkiImporter.preview(context, broken, newTempDir("anki_in4")) }.exceptionOrNull()
        assertTrue(error is AnkiException)
    }

    @Test
    fun zstdOnlyArchiveIsReportedAsUnsupported() {
        val file = File(newTempDir("anki_zstd"), "new.apkg")
        java.util.zip.ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("collection.anki21b"))
            zip.write(byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte()))
            zip.closeEntry()
        }
        val error = runCatching { AnkiImporter.preview(context, file, newTempDir("anki_in5")) }.exceptionOrNull()
        assertTrue(error is AnkiUnsupportedException)
        assertTrue(error!!.message!!.contains("zstd"))
    }

    @Test
    fun emptyBankIsRejectedBeforeWritingAZip() {
        val bank = com.yiqiu.shirohaquiz.state.QuizBank(id = "b4", name = "空库", questions = emptyList())
        val apkg = File(newTempDir("anki_empty"), "empty.apkg")
        val error = runCatching { AnkiExporter.export(bank, apkg) }.exceptionOrNull()
        assertTrue(error is AnkiException)
        assertFalse(apkg.isFile)
    }

    @Test
    fun importedBankIsRegisteredInRepository() {
        com.yiqiu.shirohaquiz.state.QuizRepository.resetForTesting()
        com.yiqiu.shirohaquiz.state.QuizRepository.init(context)
        val bank = com.yiqiu.shirohaquiz.state.QuizBank(id = "b5", name = "落库测试", questions = sampleQuestions(null))
        val apkg = File(newTempDir("anki_bank"), "bank.apkg")
        AnkiExporter.export(bank, apkg, deckName = "落库测试")

        val preview = AnkiImporter.importIntoBank(context, apkg, newTempDir("anki_in6"))
        assertNotNull(preview)
        val imported = com.yiqiu.shirohaquiz.state.QuizRepository.banks.first { it.name == "落库测试" }
        assertEquals(3, imported.questions.size)
        assertTrue(imported.questions.first().question.contains("\\frac"))
        com.yiqiu.shirohaquiz.state.QuizRepository.resetForTesting()
    }
}
