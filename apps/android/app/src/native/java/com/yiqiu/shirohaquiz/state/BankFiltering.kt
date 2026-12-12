package com.yiqiu.shirohaquiz.state

/**
 * 收藏夹 / 错题本的题库筛选纯逻辑（无 Compose 依赖，便于单测）。
 *
 * 语义统一：`bankId == null` 表示全部题库，否则只保留该题库的条目。
 * 不存在的题库 id 视为「空结果」而不是「全部」，避免用户删库后误看到全量数据。
 */
object BankFiltering {

    fun <T> byBank(items: List<T>, bankId: String?, bankIdOf: (T) -> String): List<T> {
        if (bankId == null) return items
        return items.filter { bankIdOf(it) == bankId }
    }

    fun <T> countsByBank(items: List<T>, bankIdOf: (T) -> String): Map<String, Int> =
        items.groupingBy(bankIdOf).eachCount()

    /**
     * 校验持久化的筛选 id：题库已不存在时回退到「全部」，
     * 防止删库后列表永远空着、用户找不到原因。
     */
    fun sanitize(bankId: String?, existingBankIds: Collection<String>): String? =
        bankId?.takeIf { id -> id in existingBankIds }
}
