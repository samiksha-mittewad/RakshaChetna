package com.rakshachetna.app.data.remote

import android.content.Context
import com.rakshachetna.app.BuildConfig
import com.rakshachetna.app.data.local.SecureSessionStore
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.CodeVerifierCache
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.logging.LogLevel
import io.github.jan.supabase.postgrest.Postgrest
import io.ktor.client.engine.android.Android
import kotlinx.coroutines.sync.Mutex

internal const val ConfirmRedirect = "com.rakshachetna.app://auth/confirm"
internal const val RecoveryRedirect = "com.rakshachetna.app://auth/recovery"

internal class SupabaseBackend private constructor(context: Context) {
    val storage = SecureSessionStore(context)
    val sessionActionLock = Mutex()
    val client = if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_PUBLISHABLE_KEY.isBlank()) {
        null
    } else createSupabaseClient(BuildConfig.SUPABASE_URL.trimEnd('/'), BuildConfig.SUPABASE_PUBLISHABLE_KEY) {
        httpEngine = Android.create()
        defaultLogLevel = LogLevel.NONE
        install(Auth) {
            flowType = FlowType.PKCE
            sessionManager = storage
            codeVerifierCache = object : CodeVerifierCache {
                override suspend fun saveCodeVerifier(codeVerifier: String) = storage.write("verifier", codeVerifier)
                override suspend fun loadCodeVerifier() = storage.read("verifier")
                override suspend fun deleteCodeVerifier() = storage.write("verifier", null)
            }
        }
        install(Postgrest)
    }
    companion object {
        @Volatile private var instance: SupabaseBackend? = null

        fun get(context: Context): SupabaseBackend = instance ?: synchronized(this) {
            instance ?: SupabaseBackend(context.applicationContext).also { instance = it }
        }
    }
}
