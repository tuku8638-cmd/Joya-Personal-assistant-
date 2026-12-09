package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.KeyStorageMode
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretStore {
    fun getKey(alias: String): String?
    fun setKey(alias: String, secret: String, mode: KeyStorageMode)
    fun removeKey(alias: String)
    fun hasKey(alias: String): Boolean
    fun getStorageMode(alias: String): KeyStorageMode
    fun maskedPreview(alias: String): String
    fun clearAllPersistedKeys()
}

/**
 * Stores API keys strictly in volatile RAM (session-only) or in an Android Keystore
 * AES-256-GCM encrypted file excluded from backups, logs, and exported settings.
 */
class AndroidKeystoreSecretVault(context: Context) : SecretStore {

    private val appContext = context.applicationContext
    private val sessionKeys = ConcurrentHashMap<String, String>()
    private val vaultFile = File(appContext.filesDir, VAULT_FILE_NAME)
    private val lock = Any()

    override fun getKey(alias: String): String? {
        sessionKeys[alias]?.let { return it }
        return synchronized(lock) {
            readVaultMap()[alias]
        }
    }

    override fun setKey(alias: String, secret: String, mode: KeyStorageMode) {
        val trimmed = secret.trim()
        if (trimmed.isEmpty()) {
            removeKey(alias)
            return
        }
        when (mode) {
            KeyStorageMode.SESSION_ONLY -> {
                sessionKeys[alias] = trimmed
                synchronized(lock) {
                    val map = readVaultMap().toMutableMap()
                    if (map.remove(alias) != null) {
                        writeVaultMap(map)
                    }
                }
            }
            KeyStorageMode.KEYSTORE_ENCRYPTED -> {
                sessionKeys.remove(alias)
                synchronized(lock) {
                    val map = readVaultMap().toMutableMap()
                    map[alias] = trimmed
                    writeVaultMap(map)
                }
            }
        }
    }

    override fun removeKey(alias: String) {
        sessionKeys.remove(alias)
        synchronized(lock) {
            val map = readVaultMap().toMutableMap()
            if (map.remove(alias) != null) {
                writeVaultMap(map)
            }
        }
    }

    override fun hasKey(alias: String): Boolean = !getKey(alias).isNullOrBlank()

    override fun getStorageMode(alias: String): KeyStorageMode {
        if (sessionKeys.containsKey(alias)) return KeyStorageMode.SESSION_ONLY
        val persisted = synchronized(lock) { readVaultMap().containsKey(alias) }
        return if (persisted) KeyStorageMode.KEYSTORE_ENCRYPTED else KeyStorageMode.SESSION_ONLY
    }

    override fun maskedPreview(alias: String): String {
        val raw = getKey(alias) ?: return "Not set"
        return maskSecret(raw)
    }

    override fun clearAllPersistedKeys() {
        synchronized(lock) {
            if (vaultFile.exists()) {
                vaultFile.delete()
            }
        }
    }

    private fun readVaultMap(): Map<String, String> {
        if (!vaultFile.exists()) return emptyMap()
        return runCatching {
            val payload = JSONObject(vaultFile.readText(Charsets.UTF_8))
            val iv = Base64.decode(payload.getString("iv"), Base64.NO_WRAP)
            val cipherText = Base64.decode(payload.getString("data"), Base64.NO_WRAP)
            val key = getOrCreateSecretKey() ?: return emptyMap()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val plain = String(cipher.doFinal(cipherText), Charsets.UTF_8)
            val json = JSONObject(plain)
            val result = mutableMapOf<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                result[k] = json.getString(k)
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun writeVaultMap(map: Map<String, String>) {
        if (map.isEmpty()) {
            if (vaultFile.exists()) vaultFile.delete()
            return
        }
        val key = getOrCreateSecretKey() ?: run {
            // If AndroidKeyStore is unavailable (e.g., Robolectric JVM), keep in volatile RAM only
            map.forEach { (k, v) -> sessionKeys[k] = v }
            return
        }
        val json = JSONObject()
        map.forEach { (k, v) -> json.put(k, v) }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val encrypted = cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        val envelope = JSONObject().apply {
            put("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        }
        vaultFile.writeText(envelope.toString(), Charsets.UTF_8)
    }

    private fun getOrCreateSecretKey(): SecretKey? {
        return runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        }.getOrNull()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "joya_assistant_master_aes_key"
        private const val VAULT_FILE_NAME = "joya_keystore_vault.bin"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"

        fun providerAlias(providerId: String): String = "provider_key_$providerId"
        const val ELEVENLABS_ALIAS: String = "elevenlabs_api_key"

        fun maskSecret(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return "Not set"
            if (trimmed.length <= 6) return "••••••"
            return "${trimmed.take(3)}••••••${trimmed.takeLast(4)}"
        }
    }
}
