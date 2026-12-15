package com.yiqiu.shirohaquiz.core.vault

/**
 * 工作区文件系统的最小抽象。
 *
 * 真正落地在 SAF（`content://`）上，但扫描 / 防重 / 解析这些逻辑不需要知道 SAF 的存在，
 * 于是抽出一层，让单元测试可以用内存实现跑完整流程，而不必准备 DocumentsProvider。
 *
 * 路径一律相对工作区根目录，用 `/` 分隔，例如 `inbox/考研单词.xlsx`。
 */
interface WorkspaceFs {

    data class FileEntry(
        val name: String,
        val path: String,
        val lastModified: Long,
        val size: Long
    )

    /** 列出某个目录下的直接文件（不含子目录）。目录不存在时返回空列表。 */
    fun listFiles(dir: String): List<FileEntry>

    /** 读整个文件；不存在或读取失败返回 null。 */
    fun read(path: String): ByteArray?

    /** 覆盖写；父目录不存在时尝试创建。失败返回 false，不抛异常。 */
    fun write(path: String, bytes: ByteArray): Boolean

    /** 路径是否存在（文件或目录都算）。默认实现靠读文件猜测，SAF 实现会直接查子项。 */
    fun exists(path: String): Boolean = read(path) != null
}