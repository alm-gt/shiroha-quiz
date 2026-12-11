package com.yiqiu.shirohaquiz.inbox

import android.content.Context
import com.yiqiu.shirohaquiz.core.vault.VaultWorkspace
import com.yiqiu.shirohaquiz.core.vault.WorkspaceFs
import com.yiqiu.shirohaquiz.importer.model.Question
import com.yiqiu.shirohaquiz.importer.parser.QuizImportParser
import com.yiqiu.shirohaquiz.importer.parser.TextImportDecoder
import com.yiqiu.shirohaquiz.state.QuizRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 工作区 Inbox：把电脑同步进来的文件在冷启动时静默变成题库。
 *
 * 三段式，职责分明：
 * 1. `plan`（IO）：列 `inbox/`、按 manifest 判重、解码 + 解析。**不碰 QuizRepository**。
 * 2. `apply`（主线程）：落库、挂到「工作区导入」文件夹、写日志。
 * 3. `writeManifest`（IO）：把本次成功的文件与时间戳回写。
 *
 * 这样拆开是为了两件事：解析失败绝不至于把状态写坏；以及单测能用内存 FS 跑完整流程。
 */
object InboxImporter {

    const val FOLDER_NAME = "工作区导入"

    data class Plan(
        val fileName: String,
        val bankName: String,
        val kind: InboxKind,
        val lastModified: Long,
        val isUpdate: Boolean,
        val questions: List<Question> = emptyList(),
        val jsonText: String? = null,
        val error: String? = null
    )

    data class Outcome(
        val importedBanks: List<String> = emptyList(),
        val failures: List<Pair<String, String>> = emptyList(),
        val skipped: Int = 0
    ) {
        val isEmpty: Boolean get() = importedBanks.isEmpty() && failures.isEmpty()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** 冷启动入口：没有工作区时直接返回，不产生任何开销。 */
    fun trigger(context: Context) {
        val app = context.applicationContext
        scope.launch {
            runCatching { run(app) }
        }
    }

    suspend fun run(context: Context): Outcome? {
        val fs = VaultWorkspace.workspaceFs(context) ?: return null
        return runWith(context, fs)
    }

    /** 供测试与调用方复用：显式传入文件系统。 */
    suspend fun runWith(
        context: Context,
        fs: WorkspaceFs,
        now: Long = System.currentTimeMillis()
    ): Outcome {
        val manifestRaw = withContext(Dispatchers.IO) {
            runCatching { fs.read(InboxManifest.FILE_NAME)?.toString(Charsets.UTF_8) }.getOrNull()
        }
        val manifest = InboxManifest.parse(manifestRaw)
        val plans = plan(fs, manifest, now)
        val outcome = apply(context, plans, now)
        if (outcome.importedBanks.isNotEmpty()) {
            plans.filter { it.error == null }.forEach { plan ->
                manifest[plan.fileName] = InboxManifest.nextEntry(
                    fileName = plan.fileName,
                    lastModified = plan.lastModified,
                    now = now,
                    entries = manifest
                )
            }
            withContext(Dispatchers.IO) {
                runCatching {
                    fs.write(InboxManifest.FILE_NAME, InboxManifest.render(manifest).toByteArray(Charsets.UTF_8))
                }
            }
        }
        return outcome
    }

    /**
     * 纯 IO：扫描 + 判重 + 解析。任何单个文件的异常都收敛成 `Plan.error`，
     * 不会向外抛，也不会中断其它文件。
     */
    suspend fun plan(fs: WorkspaceFs, manifest: Map<String, InboxManifest.Entry>, now: Long): List<Plan> =
        withContext(Dispatchers.IO) {
            val files = runCatching { fs.listFiles(VaultWorkspace.INBOX_DIR) }.getOrDefault(emptyList())
            files
                .filter { kindOf(it.name) != null }
                .filter { InboxManifest.shouldImport(it.name, it.lastModified, manifest) }
                .sortedBy { it.name }
                .map { file -> parseOne(fs, file, manifest, now) }
        }

    private fun kindOf(fileName: String): InboxKind? {
        if (InboxKind.isExcluded(fileName)) return null
        return InboxKind.of(fileName)
    }

    private fun parseOne(
        fs: WorkspaceFs,
        file: WorkspaceFs.FileEntry,
        manifest: Map<String, InboxManifest.Entry>,
        now: Long
    ): Plan {
        val kind = requireNotNull(kindOf(file.name))
        val existing = manifest[file.name]
        val isUpdate = existing != null
        val baseName = file.name.substringBeforeLast('.').trim().ifBlank { "工作区导入" }
        val bankName = if (isUpdate) {
            "$baseName (更新 ${SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date(now))})"
        } else {
            baseName
        }
        val bytes = runCatching { fs.read(file.path) }.getOrNull()
            ?: return Plan(file.name, bankName, kind, file.lastModified, isUpdate, error = "文件无法读取")

        return when (kind) {
            InboxKind.JSON -> {
                val text = runCatching { bytes.toString(Charsets.UTF_8) }.getOrNull()
                if (text.isNullOrBlank()) {
                    Plan(file.name, bankName, kind, file.lastModified, isUpdate, error = "文件内容为空")
                } else {
                    Plan(file.name, bankName, kind, file.lastModified, isUpdate, jsonText = text)
                }
            }
            InboxKind.TEXT, InboxKind.OFFICE -> {
                when (val decoded = TextImportDecoder.decodeDetailed(bytes, file.name)) {
                    is TextImportDecoder.DecodeResult.Failure ->
                        Plan(file.name, bankName, kind, file.lastModified, isUpdate, error = decoded.userMessage)
                    is TextImportDecoder.DecodeResult.Success -> {
                        if (decoded.text.isBlank()) {
                            Plan(file.name, bankName, kind, file.lastModified, isUpdate, error = "没有读到题目内容")
                        } else {
                            val parsed = runCatching { QuizImportParser.parseStandardText(decoded.text) }.getOrNull()
                            val questions = parsed?.questions.orEmpty()
                            if (questions.isEmpty()) {
                                Plan(file.name, bankName, kind, file.lastModified, isUpdate, error = "未能识别出题目")
                            } else {
                                Plan(file.name, bankName, kind, file.lastModified, isUpdate, questions = questions)
                            }
                        }
                    }
                }
            }
        }
    }

    /** 主线程：落库 + 挂文件夹 + 写日志。幂等性由 manifest 保证，这里不再判重。 */
    fun apply(context: Context, plans: List<Plan>, now: Long = System.currentTimeMillis()): Outcome {
        if (plans.isEmpty()) return Outcome()
        val folderId = ensureFolder(context)
        val imported = mutableListOf<String>()
        val failures = mutableListOf<Pair<String, String>>()

        plans.forEach { plan ->
            val error = plan.error
            if (error != null) {
                InboxImportLog.record(context, ok = false, fileName = plan.fileName, message = error, now = now)
                failures += plan.fileName to error
                return@forEach
            }
            val beforeIds = QuizRepository.banks.map { it.id }.toSet()
            val outcomeMessage = runCatching {
                if (plan.kind == InboxKind.JSON) {
                    QuizRepository.importBackupJson(context, plan.jsonText.orEmpty())
                } else {
                    QuizRepository.importBank(context, plan.bankName, plan.questions)
                    null
                }
            }.getOrElse { "解析或写入失败：${it.message ?: it::class.simpleName}" }

            val newBankIds = QuizRepository.banks.map { it.id }.filterNot { it in beforeIds }
            if (newBankIds.isEmpty()) {
                val message = outcomeMessage?.takeIf { it.isNotBlank() } ?: "没有导入任何题库"
                InboxImportLog.record(context, ok = false, fileName = plan.fileName, message = message, now = now)
                failures += plan.fileName to message
                return@forEach
            }

            val targetName = if (plan.isUpdate) uniqueBankName(context, plan.bankName) else null
            newBankIds.forEachIndexed { index, bankId ->
                QuizRepository.moveBankToFolder(
                    context = context,
                    bankId = bankId,
                    folderId = folderId,
                    newName = if (index == 0) targetName else null
                )
            }
            val bankNames = newBankIds.mapNotNull { id -> QuizRepository.banks.firstOrNull { it.id == id }?.name }
            imported += bankNames
            InboxImportLog.record(
                context = context,
                ok = true,
                fileName = plan.fileName,
                message = "导入 ${plan.questions.size.takeIf { it > 0 } ?: bankNames.size} 个题目 · ${bankNames.joinToString("、")}",
                now = now
            )
        }
        return Outcome(imported, failures, skipped = 0)
    }

    private fun ensureFolder(context: Context): String? {
        QuizRepository.foldersIn(null).firstOrNull { it.name == FOLDER_NAME }?.let { return it.id }
        return QuizRepository.createFolder(context, FOLDER_NAME, null)
    }

    private fun uniqueBankName(context: Context, desired: String): String {
        val taken = QuizRepository.banks.map { it.name }.toSet()
        if (desired !in taken) return desired
        var suffix = 2
        while ("$desired ($suffix)" in taken) suffix++
        return "$desired ($suffix)"
    }
}