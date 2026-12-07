package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProviderEntity::class,
        ModelEntity::class,
        TaskHistoryEntity::class,
        WorkflowEntity::class,
        MemoryEntity::class,
        ExecutionEventEntity::class,
        TranslationCacheEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DaiDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun modelDao(): ModelDao
    abstract fun taskHistoryDao(): TaskHistoryDao
    abstract fun workflowDao(): WorkflowDao
    abstract fun memoryDao(): MemoryDao
    abstract fun executionEventDao(): ExecutionEventDao
    abstract fun translationCacheDao(): TranslationCacheDao

    companion object {
        @Volatile
        private var INSTANCE: DaiDatabase? = null

        fun getInstance(context: Context): DaiDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DaiDatabase::class.java,
                    "dai_assistant.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
