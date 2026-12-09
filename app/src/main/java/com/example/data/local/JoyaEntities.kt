package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "providers")
data class ProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val modelId: String,
    val isEnabled: Boolean,
    val sortOrder: Int,
    val lastLatencyMs: Long? = null,
    val cachedModelsJson: String = "[]",
    val storageMode: String = "SESSION_ONLY"
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val role: String,
    val content: String,
    val mode: String,
    val providerName: String? = null,
    val modelUsed: String? = null,
    val voiceEngineUsed: String? = null,
    val localLatencyMs: Long? = null,
    val aiTtftMs: Long? = null,
    val totalLatencyMs: Long? = null,
    val timestamp: Long
)

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
    @PrimaryKey val id: String,
    val content: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long
)
