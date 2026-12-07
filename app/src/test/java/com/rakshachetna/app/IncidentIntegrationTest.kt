package com.rakshachetna.app

import com.rakshachetna.app.data.local.IncidentQueue
import com.rakshachetna.app.data.local.IncidentQueueStorage
import com.rakshachetna.app.data.remote.AlertIntent
import com.rakshachetna.app.data.remote.EvidenceMetadata
import com.rakshachetna.app.data.remote.IncidentApi
import com.rakshachetna.app.data.remote.IncidentFailure
import com.rakshachetna.app.data.remote.IncidentHeatMap
import com.rakshachetna.app.data.remote.IncidentInput
import com.rakshachetna.app.data.remote.IncidentKind
import com.rakshachetna.app.data.remote.IncidentRisk
import com.rakshachetna.app.data.remote.IncidentStatus
import com.rakshachetna.app.data.remote.IncidentTokens
import com.rakshachetna.app.data.remote.incidentJson
import com.rakshachetna.app.data.remote.retryAfterMillis
import com.rakshachetna.app.data.repository.IncidentSync
import com.rakshachetna.app.data.repository.SyncOutcome
import com.rakshachetna.app.data.repository.accountKey
import com.rakshachetna.app.data.repository.incidentBackoffMillis
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

class IncidentIntegrationTest {
    private val owner = "01234567-89ab-4def-8012-000000000001"
    private val other = "01234567-89ab-4def-8012-000000000002"
    private val id = "01234567-89ab-4def-8012-000000000003"
    private val nextId = "01234567-89ab-4def-8012-000000000004"
    private val input = IncidentInput(id, IncidentKind.Sos, "2025-04-02T03:20:00Z", IncidentRisk.High)
    private val origin = "https://example.invalid/api/v1"
    private val row = """
        {"id":"$id","kind":"sos","occurred_at":"2025-04-02T03:20:00Z","received_at":"2025-04-02T03:20:01Z",
        "risk_level":"high","latitude":null,"longitude":null,"detection_summary":null,"status":"open"}
    """.trimIndent()

    @Test fun identityRefreshUsesOnlyNewTokenAndMatchesBeforeWrite() = runBlocking {
        val calls = mutableListOf<Pair<String, String?>>()
        var active = "initial-test-token"
        var refreshed = 0
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val header = request.headers[HttpHeaders.Authorization]
            calls += path to header
            when {
                path.endsWith("/auth/me") && header == "Bearer initial-test-token" ->
                    respond("", HttpStatusCode.Unauthorized)
                path.endsWith("/auth/me") -> respond("""{"user_id":"$owner"}""")
                else -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals(input, incidentJson.decodeFromString<IncidentInput>((request.body as TextContent).text))
                    respond(row, HttpStatusCode.OK)
                }
            }
        }
        HttpClient(engine).use { http ->
            val api = IncidentApi(origin, IncidentTokens { requested, rejected ->
                assertEquals(owner, requested)
                if (rejected != null) {
                    assertEquals("initial-test-token", rejected)
                    active = "refreshed-test-token"
                    refreshed++
                }
                active
            }, http)
            assertEquals(id, api.create(owner, input).id)
        }
        assertEquals(1, refreshed)
        assertEquals(listOf(
            "/api/v1/auth/me" to "Bearer initial-test-token",
            "/api/v1/auth/me" to "Bearer refreshed-test-token",
            "/api/v1/incidents" to "Bearer refreshed-test-token"
        ), calls)
    }

    @Test fun mismatchedBackendIdentityDoesNotStartIncidentRequest() = runBlocking {
        var requests = 0
        HttpClient(MockEngine {
            requests++
            respond("""{"user_id":"$other"}""")
        }).use { http ->
            val api = IncidentApi(origin, IncidentTokens { _, _ -> "test-token" }, http)
            assertEquals("Backend identity does not match this account.", capture { api.create(owner, input) }.messageForUser)
        }
        assertEquals(1, requests)
    }

    @Test fun changedAccountAfterIdentityCannotUseVerifiedRequest() = runBlocking {
        var requests = 0
        var checks = 0
        HttpClient(MockEngine {
            requests++
            respond("""{"user_id":"$owner"}""")
        }).use { http ->
            val api = IncidentApi(origin, IncidentTokens { _, _ ->
                if (++checks > 1) throw IncidentFailure(401)
                "old-account-test-token"
            }, http)
            assertEquals(401, capture { api.create(owner, input) }.code)
        }
        assertEquals(1, requests)
    }

    @Test fun expiredTokenRetryOccursOnlyOnce() = runBlocking {
        var requests = 0
        var refreshes = 0
        HttpClient(MockEngine {
            requests++
            respond("", HttpStatusCode.Unauthorized)
        }).use { http ->
            val api = IncidentApi(origin, IncidentTokens { _, rejected ->
                if (rejected != null) refreshes++
                "test-token"
            }, http)
            assertEquals(401, capture { api.list(owner, null) }.code)
        }
        assertEquals(2, requests)
        assertEquals(1, refreshes)
    }

    @Test fun exactHistoryPaginationPatchAndDeleteUseBackendContracts() = runBlocking {
        HttpClient(MockEngine { request ->
            when {
                request.url.encodedPath.endsWith("/auth/me") -> respond("""{"user_id":"$owner"}""")
                request.method == HttpMethod.Patch -> {
                    assertTrue(request.url.encodedPath.endsWith("/incidents/$id"))
                    assertEquals("""{"status":"resolved"}""", (request.body as TextContent).text)
                    respond(row.replace("open", "resolved"))
                }
                request.method == HttpMethod.Delete -> {
                    assertTrue(request.url.encodedPath.endsWith("/incidents/$id"))
                    respond("", HttpStatusCode.NoContent)
                }
                else -> {
                    assertEquals(id, request.url.parameters["cursor"])
                    respond("""{"items":[$row],"next_cursor":null}""")
                }
            }
        }).use { http ->
            val api = IncidentApi(origin, IncidentTokens { _, _ -> "test-token" }, http)
            val page = api.list(owner, id)
            assertEquals(IncidentRisk.High, page.items.single().risk)
            assertNull(page.nextCursor)
            assertEquals(IncidentStatus.Resolved, api.update(owner, id, IncidentStatus.Resolved).status)
            api.delete(owner, id)
        }
    }

    @Test fun parsesPrivateMapAlertAndEvidenceMetadata() {
        val map = incidentJson.decodeFromString<IncidentHeatMap>(
            """{"days":30,"cell_degrees":0.1,"minimum_count":3,"cells":[{"latitude_floor":19.0,"longitude_floor":72.9,"count":4}],"truncated":false}"""
        )
        assertEquals(4, map.cells.single().count)
        assertEquals(72.9, map.cells.single().longitudeFloor, 0.0)
        val alert = incidentJson.decodeFromString<AlertIntent>(
            """{"id":"$nextId","incident_id":"$id","channel":"call","delivery_status":"not_sent","recorded_at":"2025-04-02T03:20:00Z"}"""
        )
        assertEquals("not_sent", alert.deliveryStatus)
        val evidence = incidentJson.decodeFromString<EvidenceMetadata>(
            """{"id":"$nextId","incident_id":"$id","media_type":"image/jpeg","size_bytes":12,"sha256":"${"a".repeat(64)}","captured_at":"2025-04-02T03:20:00Z"}"""
        )
        assertEquals(12L, evidence.sizeBytes)
        assertEquals(id, evidence.incidentId)
    }

    @Test fun invalidPairedCoordinatesAndSummaryAreRejectedBeforeWrite() {
        assertTrue(runCatching { input.copy(latitude = 19.0) }.isFailure)
        assertTrue(runCatching { input.copy(latitude = Double.NaN, longitude = 75.0) }.isFailure)
        assertTrue(runCatching { input.copy(summary = "a".repeat(501)) }.isFailure)
    }

    @Test fun sameIdIsDurableAcrossQueueRestartAndDuplicateAdd() = runBlocking {
        val storage = MemoryQueue()
        val first = IncidentQueue(storage)
        first.add(owner, input)
        first.add(owner, input)
        val restored = IncidentQueue(storage)
        assertEquals(input, restored.read(owner).entries.single().input)
        assertTrue(runCatching { restored.add(owner, input.copy(risk = IncidentRisk.Low)) }.isFailure)
        assertEquals(input, restored.read(owner).entries.single().input)
    }

    @Test fun queuesAndWorkerAccountKeysAreIsolated() = runBlocking {
        val storage = MemoryQueue()
        val queue = IncidentQueue(storage)
        queue.add(owner, input)
        queue.add(other, input.copy(id = nextId))
        val sent = mutableListOf<Pair<String, String>>()
        val sync = IncidentSync(queue, { account, incident -> sent += account to incident.id })
        assertEquals(SyncOutcome.Complete, sync.drain(other))
        assertEquals(listOf(other to nextId), sent)
        assertEquals(input, queue.read(owner).entries.single().input)
        assertTrue(queue.read(other).entries.isEmpty())
        assertNotEquals(accountKey(owner), accountKey(other))
    }

    @Test fun lostResponseRetriesSameBodyOnlyAfterDeferredWindow() = runBlocking {
        val storage = MemoryQueue()
        val queue = IncidentQueue(storage)
        queue.add(owner, input)
        var now = 1_000L
        val attempts = mutableListOf<IncidentInput>()
        val write: suspend (String, IncidentInput) -> Unit = { _, incident ->
            attempts += incident
            if (attempts.size == 1) throw IncidentFailure(503, retryAfterMillis = 30_000)
        }
        val sync = IncidentSync(queue, write, now = { now }, jitter = { 1_000 })
        assertEquals(SyncOutcome.Retry, sync.drain(owner))
        assertEquals(31_000L, queue.read(owner).notBeforeMillis)
        val restartedSync = IncidentSync(IncidentQueue(storage), write, now = { now }, jitter = { 0 })
        assertEquals(SyncOutcome.Retry, restartedSync.drain(owner))
        assertEquals(listOf(input), attempts)
        now = 31_000
        assertEquals(SyncOutcome.Complete, restartedSync.drain(owner))
        assertEquals(listOf(input, input), attempts)
        assertTrue(queue.read(owner).entries.isEmpty())
    }

    @Test fun permanentConflictDoesNotBlockAnotherIncidentOrRetry() = runBlocking {
        val queue = IncidentQueue(MemoryQueue())
        queue.add(owner, input)
        queue.add(owner, input.copy(id = nextId))
        val sent = mutableListOf<String>()
        val sync = IncidentSync(queue, { _, incident ->
            sent += incident.id
            if (incident.id == id) throw IncidentFailure(409)
        })
        assertEquals(SyncOutcome.Complete, sync.drain(owner))
        assertEquals(SyncOutcome.Complete, sync.drain(owner))
        assertEquals(listOf(id, nextId), sent)
        assertTrue(queue.read(owner).entries.single().issue.orEmpty().contains("conflict"))
    }

    @Test fun unavailableSessionKeepsQueueForSameOwner() = runBlocking {
        val queue = IncidentQueue(MemoryQueue())
        queue.add(owner, input)
        val sync = IncidentSync(queue, { _, _ -> throw IncidentFailure(401) })
        assertEquals(SyncOutcome.NeedsAccount, sync.drain(owner))
        assertEquals(input, queue.read(owner).entries.single().input)
        assertNull(queue.read(owner).entries.single().issue)
    }

    @Test fun rateLimitAndSafeBackoffAreParsed() = runBlocking {
        HttpClient(MockEngine { request ->
            if (request.url.encodedPath.endsWith("/auth/me")) respond("""{"user_id":"$owner"}""")
            else respond("{}", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "90"))
        }).use { http ->
            val api = IncidentApi(origin, IncidentTokens { _, _ -> "test-token" }, http)
            val failure = capture { api.list(owner, null) }
            assertTrue(failure.temporary)
            assertEquals(90_000L, failure.retryAfterMillis)
        }
        assertEquals(30_000L, retryAfterMillis("Wed, 02 Apr 2025 03:20:30 GMT", Instant.parse("2025-04-02T03:20:00Z")))
        assertEquals(90_000L, incidentBackoffMillis(0, 90_000, 5_000))
        assertEquals(25_000L, incidentBackoffMillis(1, null, 5_000))
        assertFalse(IncidentFailure(410).temporary)
    }

    private suspend fun capture(action: suspend () -> Unit): IncidentFailure {
        try {
            action()
            fail("Expected IncidentFailure")
            error("unreachable")
        } catch (failure: IncidentFailure) {
            return failure
        }
    }

    private class MemoryQueue : IncidentQueueStorage {
        private val files = mutableMapOf<String, String>()
        override suspend fun read(name: String): String? = files[name]
        override suspend fun write(name: String, value: String?) {
            if (value == null) files.remove(name) else files[name] = value
        }
    }
}
