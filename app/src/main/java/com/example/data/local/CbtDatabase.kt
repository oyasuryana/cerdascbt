package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        StudentProfileEntity::class,
        ExamSessionEntity::class,
        QuestionEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class CbtDatabase : RoomDatabase() {
    abstract fun studentProfileDao(): StudentProfileDao
    abstract fun examDao(): ExamDao

    companion object {
        @Volatile
        private var INSTANCE: CbtDatabase? = null

        fun getInstance(context: Context): CbtDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CbtDatabase::class.java,
                    "cerdascbt_sqlite.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
