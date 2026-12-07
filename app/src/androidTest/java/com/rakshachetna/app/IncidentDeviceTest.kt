package com.rakshachetna.app

import android.security.NetworkSecurityPolicy
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rakshachetna.app.data.local.IncidentQueue
import com.rakshachetna.app.data.local.IncidentQueueStorage
import com.rakshachetna.app.data.local.SecureSessionStore
import com.rakshachetna.app.data.remote.IncidentInput
import com.rakshachetna.app.data.remote.IncidentKind
import com.rakshachetna.app.data.remote.IncidentRisk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class IncidentDeviceTest {
    @Test fun encryptedQueueRestoresAndIsolatesOwners() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val owner = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val input = IncidentInput(UUID.randomUUID().toString(), IncidentKind.Sos, Instant.now().toString(), IncidentRisk.Unknown)
        fun openQueue(): IncidentQueue {
            val storage = SecureSessionStore(context)
            return IncidentQueue(object : IncidentQueueStorage {
                override suspend fun read(name: String) = storage.read(name, discardUnreadable = false)
                override suspend fun write(name: String, value: String?) = storage.write(name, value)
            })
        }
        val first = openQueue()
        try {
            first.add(owner, input)
            val file = File(context.noBackupFilesDir, "incident_outbox_$owner")
            assertTrue(file.isFile)
            assertFalse(file.readBytes().decodeToString().contains(input.id))
            val restored = openQueue()
            assertEquals(input, restored.read(owner).entries.single().input)
            assertTrue(restored.read(other).entries.isEmpty())
        } finally {
            first.remove(owner, input.id)
        }
    }

    @Test fun adbReverseReachesBackendAndRequiresAuth() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifyLoopback") == "true")
        val policy = NetworkSecurityPolicy.getInstance()
        assertTrue(policy.isCleartextTrafficPermitted("127.0.0.1"))
        assertFalse(policy.isCleartextTrafficPermitted("example.invalid"))
        val base = "http://127.0.0.1:8000/api/v1"
        assertEquals(200, status("$base/health"))
        assertEquals(200, status("$base/health/db"))
        assertEquals(401, status("$base/auth/me"))
    }

    private fun status(url: String): Int {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 10_000
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }
}
