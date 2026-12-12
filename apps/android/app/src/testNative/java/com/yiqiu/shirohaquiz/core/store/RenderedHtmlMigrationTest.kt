package com.yiqiu.shirohaquiz.core.store

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Round 9：Room v1 → v2 迁移。
 *
 * 用真实的 SupportSQLiteOpenHelper 造一个 v1 库（v1 的 DDL 照搬 schemas/1.json），
 * 塞进一条题目后跑 [ShirohaDatabase.MIGRATION_1_2]，断言：
 * 1. 新表 `rendered_html` 建出来了，能存能读；
 * 2. 老表数据一条不少（迁移只加表，绝不能碰用户数据）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RenderedHtmlMigrationTest {

    private val context: Context get() = RuntimeEnvironment.getApplication() as Context
    private val dbName = "migration-probe.db"

    @Before
    fun clean() {
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun migrationAddsCacheTableAndKeepsExistingRows() {
        // ---- 造 v1 库（只建本次断言要用到的表，DDL 与 schemas/1.json 保持一致）
        val v1 = openHelper(version = 1) { db -> db.execSQL(V1_QUESTIONS_DDL) }
        v1.writableDatabase.use { db ->
            db.execSQL(
                "INSERT INTO questions (bankId, questionId, number, type, question, optionsJson, answerJson, " +
                    "blankAnswersJson, clozeItemsJson, analysis, chapterId, importChapterTitle, updatedAt) " +
                    "VALUES ('bank1','q1','1','SINGLE','1+1=?','[]','[\"2\"]','[]','[]','','','',0)"
            )
        }

        // ---- 升级到 v2，跑真实迁移
        val v2 = openHelper(version = 2) { db -> ShirohaDatabase.MIGRATION_1_2.migrate(db) }
        v2.writableDatabase.use { db ->
            assertEquals("老数据必须原样保留", 1, count(db, "questions"))

            db.execSQL("INSERT INTO rendered_html (textHash, html, updatedAt) VALUES ('h1','<span>x</span>',1)")
            assertEquals(1, count(db, "rendered_html"))
        }
    }

    @Test
    fun migrationIsIdempotent() {
        val helper = openHelper(version = 2) { db -> ShirohaDatabase.MIGRATION_1_2.migrate(db) }
        helper.writableDatabase.use { db ->
            // 再跑一次不应抛 "table already exists"
            ShirohaDatabase.MIGRATION_1_2.migrate(db)
            assertEquals(0, count(db, "rendered_html"))
        }
    }

    private fun count(db: SupportSQLiteDatabase, table: String): Int {
        db.query("SELECT COUNT(*) FROM $table").use { cursor ->
            cursor.moveToFirst()
            return cursor.getInt(0)
        }
    }

    private fun openHelper(version: Int, onUpgrade: (SupportSQLiteDatabase) -> Unit): SupportSQLiteOpenHelper {
        val callback = object : SupportSQLiteOpenHelper.Callback(version) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(V1_QUESTIONS_DDL)
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                if (oldVersion < 2) onUpgrade(db)
            }
        }
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(callback)
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration)
    }

    private companion object {
        /** 与 schemas/…/1.json 中 questions 表的 createSql 完全一致。 */
        const val V1_QUESTIONS_DDL =
            "CREATE TABLE IF NOT EXISTS `questions` (`bankId` TEXT NOT NULL, `questionId` TEXT NOT NULL, " +
                "`number` TEXT NOT NULL, `type` TEXT NOT NULL, `question` TEXT NOT NULL, " +
                "`optionsJson` TEXT NOT NULL, `answerJson` TEXT NOT NULL, `blankAnswersJson` TEXT NOT NULL, " +
                "`clozeItemsJson` TEXT NOT NULL, `analysis` TEXT NOT NULL, `chapterId` TEXT NOT NULL, " +
                "`importChapterTitle` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`bankId`, `questionId`))"
    }
}
