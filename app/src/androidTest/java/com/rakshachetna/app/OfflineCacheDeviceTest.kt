package com.rakshachetna.app

import androidx.test.platform.app.InstrumentationRegistry
import com.rakshachetna.app.data.local.AccountCache
import com.rakshachetna.app.data.local.SecureSessionStore
import com.rakshachetna.app.data.remote.Incident
import com.rakshachetna.app.data.remote.IncidentKind
import com.rakshachetna.app.data.remote.IncidentPage
import com.rakshachetna.app.data.remote.IncidentRisk
import com.rakshachetna.app.data.remote.IncidentStatus
import com.rakshachetna.app.data.repository.accountKey
import com.rakshachetna.app.domain.model.TrustedContact
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class OfflineCacheDeviceTest {
    @Test fun privateCacheReopensFromEncryptedNoBackupStorage() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val owner = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val label = "Synthetic private contact " + UUID.randomUUID()
        val incidentId = UUID.randomUUID().toString()
        val stamp = "2026-12-07T12:00:00Z"
        val record = Incident(incidentId, IncidentKind.Sos, stamp, stamp, IncidentRisk.Unknown,
            null, null, null, IncidentStatus.Open)
        fun contacts() = SecureSessionStore(context).let { storage ->
            AccountCache("device_test_contacts", ListSerializer(TrustedContact.serializer()),
                { storage.read(it) }, { name, value -> storage.write(name, value) })
        }
        fun history() = SecureSessionStore(context).let { storage ->
            AccountCache("device_test_history", IncidentPage.serializer(Incident.serializer()),
                { storage.read(it) }, { name, value -> storage.write(name, value) })
        }
        val contactsFile = "cache_device_test_contacts_${accountKey(owner)}"
        val historyFile = "cache_device_test_history_${accountKey(owner)}"
        try {
            contacts().save(owner, listOf(TrustedContact("test", label, "5550100")))
            history().save(owner, IncidentPage(listOf(record), null))
            assertEquals(label, contacts().load(owner)?.data?.single()?.name)
            assertEquals(record, history().load(owner)?.data?.items?.single())
            assertNull(contacts().load(other))
            assertNull(history().load(other))
            val encrypted = File(context.noBackupFilesDir, contactsFile)
            assertTrue(encrypted.isFile)
            assertFalse(encrypted.readBytes().decodeToString().contains(label))
        } finally {
            SecureSessionStore(context).apply { write(contactsFile, null); write(historyFile, null) }
        }
    }
}
