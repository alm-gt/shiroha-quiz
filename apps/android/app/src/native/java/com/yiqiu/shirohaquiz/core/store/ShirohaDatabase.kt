package com.yiqiu.shirohaquiz.core.store

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 结构化存储。
 *
 * v1 一次性建好五张表；后续版本若要改表，走 [androidx.room.migration.Migration]，
 * schema 已通过 kapt 导出到 app/schemas 目录，便于编写增量迁移。
 */
@Database(
    entities = [
        BankEntity::class,
        FolderEntity::class,
        QuestionEntity::class,
        FsrsStateEntity::class,
        ReviewLogEntity::class,
        RenderedHtmlEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class ShirohaDatabase : RoomDatabase() {

    abstract fun bankDao(): BankDao

    abstract fun folderDao(): FolderDao

    abstract fun questionDao(): QuestionDao

    abstract fun fsrsStateDao(): FsrsStateDao

    abstract fun reviewLogDao(): ReviewLogDao

    abstract fun renderedHtmlDao(): RenderedHtmlDao

    companion object {
        const val NAME = "shiroha-quiz.db"

        /**
         * v1 → v2：新增 DOM 渲染缓存表。
         *
         * 只加表、不改老表，因此任何已有数据都原样保留；老版本客户端看到未知表也无副作用。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `rendered_html` (
                        `textHash` TEXT NOT NULL,
                        `html` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`textHash`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun build(context: Context, inMemory: Boolean = false): ShirohaDatabase {
            val builder = if (inMemory) {
                Room.inMemoryDatabaseBuilder(context.applicationContext, ShirohaDatabase::class.java)
            } else {
                Room.databaseBuilder(context.applicationContext, ShirohaDatabase::class.java, NAME)
            }
            // 内存库只在单测里用，允许测试线程直查；正式库永远禁止主线程访问
            if (inMemory) builder.allowMainThreadQueries()
            return builder
                .addMigrations(MIGRATION_1_2)
                // 兜底：将来若有未写迁移的版本跳变，镜像表可重建（用户数据仍在备份 JSON 里）
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}