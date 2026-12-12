package com.yiqiu.shirohaquiz.state

import android.content.Context

/**
 * 收藏夹 / 错题本的「题库筛选」偏好（Round 9）。
 *
 * 单独一个 SharedPreferences 文件，不混进题库备份，避免影响备份/恢复格式与迁移校验。
 * 值语义：`null` = 全部题库；否则是题库 id。题库被删除时由调用方回退到 null，
 * 因此这里不需要做存在性校验，只负责存与取。
 */
object BankFilterPreferences {

    private const val PREFS_NAME = "shiroha_bank_filter"
    private const val KEY_FAVORITE_BANK = "favorite_bank_id"
    private const val KEY_WRONG_BOOK_BANK = "wrong_book_bank_id"

    fun favoriteBankId(context: Context): String? = read(context, KEY_FAVORITE_BANK)

    fun setFavoriteBankId(context: Context, bankId: String?) = write(context, KEY_FAVORITE_BANK, bankId)

    fun wrongBookBankId(context: Context): String? = read(context, KEY_WRONG_BOOK_BANK)

    fun setWrongBookBankId(context: Context, bankId: String?) = write(context, KEY_WRONG_BOOK_BANK, bankId)

    private fun read(context: Context, key: String): String? = runCatching {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null)
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private fun write(context: Context, key: String, bankId: String?) {
        runCatching {
            val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            if (bankId.isNullOrBlank()) editor.remove(key) else editor.putString(key, bankId)
            editor.apply()
        }
    }
}
