package com.rakshachetna.app.data.local

import com.rakshachetna.app.data.remote.incidentJson
import com.rakshachetna.app.data.repository.accountKey
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

@Serializable
internal data class CachedAccountData<T>(val owner: String, val savedAt: Long, val data: T)

internal class AccountCache<T>(
    private val name: String,
    serializer: KSerializer<T>,
    private val read: suspend (String) -> String?,
    private val write: suspend (String, String) -> Unit
) {
    private val codec = CachedAccountData.serializer(serializer)
    private fun file(owner: String) = "cache_${name}_${accountKey(owner)}"

    suspend fun load(owner: String): CachedAccountData<T>? =
        read(file(owner))?.let { incidentJson.decodeFromString(codec, it) }?.takeIf { it.owner == owner }

    suspend fun save(owner: String, data: T) {
        write(file(owner), incidentJson.encodeToString(codec, CachedAccountData(owner, System.currentTimeMillis(), data)))
    }
}
