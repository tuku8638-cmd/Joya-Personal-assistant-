package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [ProviderEntity::class, ChatMessageEntity::class, MemoryFactEntity::class],
    version = 1,
    exportSchema = false
)
abstract class JoyaDatabase : RoomDatabase() {
    abstract fun providerDao(): ProviderDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun memoryFactDao(): MemoryFactDao

    companion object {
        @Volatile
        private var INSTANCE: JoyaDatabase? = null

        fun getInstance(context: Context): JoyaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): JoyaDatabase {
            return Room.databaseBuilder(
                context,
                JoyaDatabase::class.java,
                "joya_assistant.db"
            )
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(Dispatchers.IO).launch {
                            INSTANCE?.providerDao()?.upsertAll(defaultProviders())
                        }
                    }
                })
                .build()
        }

        fun defaultProviders(): List<ProviderEntity> = listOf(
            ProviderEntity(
                id = "freemodel",
                name = "Freemodel.in",
                baseUrl = "https://freemodel.in/v1",
                modelId = "claude-haiku-5.5",
                isEnabled = true,
                sortOrder = 0,
                lastLatencyMs = null,
                cachedModelsJson = """[{"id":"claude-haiku-5.5","name":"Claude Haiku 5.5","isFree":true}]""",
                storageMode = "SESSION_ONLY"
            ),
            ProviderEntity(
                id = "openrouter",
                name = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                modelId = "openrouter/free",
                isEnabled = true,
                sortOrder = 1,
                lastLatencyMs = null,
                cachedModelsJson = """[{"id":"openrouter/free","name":"OpenRouter Free Router","isFree":true}]""",
                storageMode = "SESSION_ONLY"
            )
        )
    }
}
