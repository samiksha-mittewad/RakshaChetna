package com.rakshachetna.app.data.repository

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.rakshachetna.app.BuildConfig
import com.rakshachetna.app.data.local.IncidentQueue
import com.rakshachetna.app.data.local.IncidentQueueStorage
import com.rakshachetna.app.data.remote.IncidentApi
import com.rakshachetna.app.data.remote.IncidentFailure
import com.rakshachetna.app.data.remote.IncidentTokens
import com.rakshachetna.app.data.remote.SupabaseBackend
import com.rakshachetna.app.data.remote.incidentUuid
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal class IncidentRepository private constructor(context: Context) {
    private val workManager by lazy { WorkManager.getInstance(context) }
    private val supabase = SupabaseBackend.get(context)
    private val refreshLock = Mutex()
    @Volatile private var blockedOwner: String? = null
    private val auth = supabase.client?.auth
    val api = IncidentApi(BuildConfig.FASTAPI_BASE_URL, IncidentTokens(::token))
    val queue = IncidentQueue(object : IncidentQueueStorage {
        override suspend fun read(name: String) = supabase.storage.read(name, discardUnreadable = false)
        override suspend fun write(name: String, value: String?) = supabase.storage.write(name, value)
    })
    val sync = IncidentSync(queue, create = { owner, input ->
        val confirmed = api.create(owner, input)
        if (confirmed.id != input.id) {
            throw IncidentFailure(temporary = true, messageForUser = "The backend returned a different incident ID.")
        }
    })

    fun resume(owner: String) {
        if (blockedOwner == owner && auth?.currentSessionOrNull()?.user?.id == owner) blockedOwner = null
    }

    fun pause(owner: String) {
        blockedOwner = owner
        runCatching { workManager.cancelUniqueWork(workName(accountKey(owner))) }
    }

    fun schedule(owner: String, append: Boolean = false) {
        if (!api.configured || owner == blockedOwner) return
        val key = accountKey(owner)
        val request = OneTimeWorkRequestBuilder<IncidentSyncWorker>()
            .setInputData(workDataOf("account" to key))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(
            workName(key), if (append) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP, request
        )
    }

    suspend fun workerOwner(key: String): String? {
        val sdk = auth ?: return null
        sdk.awaitInitialization()
        if (sdk.sessionStatus.value is SessionStatus.RefreshFailure) throw IncidentFailure(temporary = true)
        val owner = sdk.currentSessionOrNull()?.user?.id ?: return null
        return owner.takeIf { accountKey(it) == key && it != blockedOwner }
    }

    private suspend fun token(owner: String, rejectedToken: String?): String {
        val sdk = auth ?: throw IncidentFailure(401)
        sdk.awaitInitialization()
        suspend fun current(): String {
            if (owner == blockedOwner || supabase.storage.read("recovery") == "active") throw IncidentFailure(401)
            if (sdk.sessionStatus.value is SessionStatus.RefreshFailure) throw IncidentFailure(temporary = true)
            val session = sdk.currentSessionOrNull()
            if (session?.user?.id != owner) throw IncidentFailure(401)
            return session.accessToken
        }
        val initial = current()
        if (rejectedToken == null || initial != rejectedToken) return initial
        return refreshLock.withLock {
            val latest = current()
            if (latest != rejectedToken) return@withLock latest
            try {
                sdk.refreshCurrentSession()
            } catch (failure: Exception) {
                if (failure is CancellationException) throw failure
                if (sdk.sessionStatus.value is SessionStatus.RefreshFailure || failure is java.io.IOException) {
                    throw IncidentFailure(temporary = true)
                }
                throw IncidentFailure(401)
            }
            current()
        }
    }

    companion object {
        @Volatile private var instance: IncidentRepository? = null

        fun get(context: Context): IncidentRepository = instance ?: synchronized(this) {
            instance ?: IncidentRepository(context.applicationContext).also { instance = it }
        }
    }
}

internal class IncidentSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val key = inputData.getString("account") ?: return Result.failure()
        val repository = IncidentRepository.get(applicationContext)
        return try {
            val owner = repository.workerOwner(key) ?: return Result.success()
            when (repository.sync.drain(owner)) {
                SyncOutcome.Retry -> Result.retry()
                SyncOutcome.Complete, SyncOutcome.NeedsAccount -> Result.success()
            }
        } catch (failure: IncidentFailure) {
            if (failure.temporary) Result.retry() else Result.success()
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            Result.failure()
        }
    }
}

internal fun accountKey(owner: String): String = MessageDigest.getInstance("SHA-256")
    .digest(incidentUuid(owner).toString().encodeToByteArray()).joinToString("") { "%02x".format(it) }

private fun workName(key: String) = "incident-sync-$key"
