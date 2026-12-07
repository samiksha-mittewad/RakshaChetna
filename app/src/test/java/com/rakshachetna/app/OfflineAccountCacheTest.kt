package com.rakshachetna.app

import com.rakshachetna.app.data.local.AccountCache
import com.rakshachetna.app.domain.model.TrustedContact
import com.rakshachetna.app.ui.screens.evidenceRecordingId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.*
import org.junit.Test

class OfflineAccountCacheTest {
    @Test fun cachedContactsSurviveRecreationAndRejectAnotherAccount() = runBlocking {
        val files = mutableMapOf<String, String>()
        val first = "9eb43d94-413d-43c3-94a1-67b8a1567951"
        val second = "9eb43d94-413d-43c3-94a1-67b8a1567952"
        val contacts = listOf(TrustedContact("1", "Test contact", "5550100"))
        fun cache() = AccountCache("contacts", ListSerializer(TrustedContact.serializer()),
            { files[it] }, { name, value -> files[name] = value })
        cache().save(first, contacts)
        assertEquals(contacts, cache().load(first)?.data)
        assertNull(cache().load(second))
        val firstBlob = files.values.single()
        cache().save(second, emptyList())
        val secondFile = files.entries.single { it.value != firstBlob }.key
        files[secondFile] = firstBlob
        assertNull(cache().load(second))
    }

    @Test fun evidenceIdsAreStablePerSosAndSelectedRecording() {
        assertEquals(evidenceRecordingId("incident-a", "audio-1"), evidenceRecordingId("incident-a", "audio-1"))
        assertNotEquals(evidenceRecordingId("incident-a", "audio-1"), evidenceRecordingId("incident-a", "audio-2"))
        assertNotEquals(evidenceRecordingId("incident-a", "audio-1"), evidenceRecordingId("incident-b", "audio-1"))
    }
}
