package com.rakshachetna.app.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class SecureSessionStore(context: Context) : SessionManager {
    private val directory = context.noBackupFilesDir
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey("raksha_auth_v1", null) as? SecretKey
            ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(
                    "raksha_auth_v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build())
                generateKey()
            }
    }

    suspend fun write(name: String, value: String?) = withContext(Dispatchers.IO) {
        synchronized(this@SecureSessionStore) {
            val file = AtomicFile(File(directory, name))
            if (value == null) {
                file.delete()
            } else {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(Cipher.ENCRYPT_MODE, key())
                    updateAAD(name.encodeToByteArray())
                }
                val bytes = cipher.iv + cipher.doFinal(value.encodeToByteArray())
                val output = file.startWrite()
                try {
                    output.write(bytes)
                    file.finishWrite(output)
                } catch (failure: Exception) {
                    file.failWrite(output)
                    throw failure
                }
            }
        }
    }

    suspend fun read(name: String, discardUnreadable: Boolean = true): String? = withContext(Dispatchers.IO) {
        synchronized(this@SecureSessionStore) {
            val file = AtomicFile(File(directory, name))
            try {
                val bytes = file.readFully()
                require(bytes.size > 12)
                Cipher.getInstance("AES/GCM/NoPadding").run {
                    init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOf(12)))
                    updateAAD(name.encodeToByteArray())
                    doFinal(bytes.copyOfRange(12, bytes.size)).decodeToString()
                }
            } catch (_: FileNotFoundException) {
                null
            } catch (failure: Exception) {
                if (!discardUnreadable) throw failure
                file.delete()
                null
            }
        }
    }

    override suspend fun saveSession(session: UserSession) = write("session", json.encodeToString(UserSession.serializer(), session))
    override suspend fun loadSession(): UserSession? = read("session")?.let {
        try {
            json.decodeFromString(UserSession.serializer(), it)
        } catch (_: IllegalArgumentException) {
            deleteSession()
            null
        }
    }
    override suspend fun deleteSession() = write("session", null)
}
