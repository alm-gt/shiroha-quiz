package com.yiqiu.shirohaquiz.core.store

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
        ReviewLogEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class ShirohaDatabase : RoomDatabase() {

    abstract fun bankDao(): BankDao

    abstract fun folderDao(): FolderDao

    abstract fun questionDao(): QuestionDao

    abstract fun fsrsStateDao(): FsrsStateDao

    abstract fun reviewLogDao(): ReviewLogDao

    companion object {
        const val NAME = "shiroha-quiz.db"

        fun build(context: Context, inMemory: Boolean = false): ShirohaDatabase {
            val builder = if (inMemory) {
                Room.inMemoryDatabaseBuilder(context.applicationContext, ShirohaDatabase::class.java)
            } else {
                Room.databaseBuilder(context.applicationContext, ShirohaDatabase::class.java, NAME)
            }
            // 内存库只在单测里用，允许测试线程直查；正式库永远禁止主线程访问
            if (inMemory) builder.allowMainThreadQueries()
            return builder
                // 只读镜像 / 日志表，遇到结构变化时重建即可，真正的用户数据仍在备份 JSON 里
                .fallbackToDestructiveMigration()
                .build()
        }
    }
}