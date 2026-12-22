package ru.klev.diary

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.klev.core.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CourseApiTest {
    private val trip = FishingTrip("Шарташ", LocalDate.of(2026, 10, 5), Method.FLOAT)
    private val device = UUID.randomUUID()
    private fun row(t: FishingTrip) = JSONObject().put("id", t.uid.toString()).put("payload", t.json)
        .put("created_at", 1).put("changed_at", 2).put("last_updated_by", "other")
    private fun decision(t: FishingTrip, action: String) = JSONObject()
        .put("id", t.uid.toString()).put("action", action).put("object", row(t))

    @get:Rule val folder = TemporaryFolder()

    @Test fun queuedRoomEditRetriesOverHttpAndAcceptsServerResult() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, JournalDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val cache = RoomCache(db.trips(), FileStorage(File(folder.root, "trips.json")) {},
            Dispatchers.IO, {})
        val outbox = Outbox(File(folder.root, "changes.json"))
        val repo = SyncRepository(cache, outbox, scope, Dispatchers.IO, Clock.systemUTC(), 30, {})
        try {
            MockWebServer().use { server ->
                val api = courseApi(Scheme.Bearer, "local-test", server.url("/todo/").toString())
                val edited = trip.copy(color = 0xff225588.toInt())
                val accepted = edited.copy(note = "Версия сервера")
                server.enqueue(MockResponse().setBody("""{"revision":0,"objects":[]}"""))
                server.enqueue(MockResponse().setResponseCode(500))
                server.enqueue(MockResponse().setBody("""{"revision":0,"objects":[]}"""))
                server.enqueue(MockResponse().setBody("""{"revision":1,"results":[${decision(accepted, "updated")}]}"""))
                runBlocking {
                    withTimeout(15000) {
                        repo.load()
                        repo.save(edited)
                        repo.connect(CourseBackend(api, device))
                        repo.sync.first { it == SyncStatus.CURRENT }
                        assertEquals(accepted, repo.get(edited.uid))
                        assertEquals(emptyList<Change>(), outbox.read())
                        repo.disconnect()
                    }
                }
                assertEquals(4, server.requestCount)
                repeat(2) {
                    assertEquals("GET", server.takeRequest().method)
                    val request = server.takeRequest()
                    assertEquals("PATCH", request.method)
                    assertEquals("Bearer local-test", request.getHeader("Authorization"))
                    val payload = JSONObject(request.body.readUtf8()).getJSONArray("objects")
                        .getJSONObject(0).getJSONObject("payload")
                    assertEquals(edited, FishingTrip.parse(payload))
                }
            }
        } finally {
            scope.cancel()
            db.close()
        }
    }

    @Test fun conflictReloadsRevisionAndPreservesUnrelatedRecords() {
        MockWebServer().use { server ->
            val api = courseApi(Scheme.Bearer, "test", server.url("/todo/").toString())
            val backend = CourseBackend(api, device)
            val another = trip.copy(uid = UUID.randomUUID(), place = "Исетское")
            val winner = trip.copy(note = "Версия сервера")
            server.enqueue(MockResponse().setBody("""{"revision":7,"objects":[]}"""))
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"errors":["unsynchronizedData"]}"""))
            server.enqueue(MockResponse().setBody("""{"revision":8,"objects":[${row(another)}]}"""))
            val results = JSONArray().put(decision(winner, "kept")).put(decision(another, "kept"))
            server.enqueue(MockResponse().setBody("""{"revision":9,"results":$results}"""))
            val actual = runBlocking { backend.synchronize(Change.Put(trip, 12)) }
            assertEquals(listOf(winner, another), actual)
            repeat(2) { i ->
                val get = server.takeRequest()
                assertEquals("/todo/objects", get.path)
                assertEquals("GET", get.method)
                assertEquals("Bearer test", get.getHeader("Authorization"))
                assertNull(get.getHeader("X-Last-Known-Revision"))
                val patch = server.takeRequest()
                assertEquals("PATCH", patch.method)
                assertEquals((7+i).toString(), patch.getHeader("X-Last-Known-Revision"))
                val records = JSONObject(patch.body.readUtf8()).getJSONArray("objects")
                assertEquals(i+1, records.length())
                assertEquals(device.toString(), records.getJSONObject(i).getString("last_updated_by"))
                if (i == 1) assertEquals(another.uid.toString(), records.getJSONObject(0).getString("id"))
            }
        }
    }

    @Test fun oauthDeletionTombstoneAndErrorResponses() {
        MockWebServer().use { server ->
            val api = courseApi(Scheme.OAuth, "test", server.url("/todo/").toString(), 30)
            val backend = CourseBackend(api, device)
            val removed = decision(trip, "removed")
            val other = decision(trip.copy(uid = UUID.randomUUID()), "kept").put("object", JSONObject.NULL)
            server.enqueue(MockResponse().setBody("""{"revision":2,"objects":[${row(trip)}]}"""))
            server.enqueue(MockResponse().setBody("""{"revision":3,"results":[$removed,$other]}"""))
            assertTrue(runBlocking { backend.synchronize(Change.Remove(trip.uid, 5)) }.isEmpty())
            assertEquals("OAuth test", server.takeRequest().getHeader("Authorization"))
            val patch = server.takeRequest()
            assertEquals("30", patch.getHeader("X-Generate-Fails"))
            assertEquals(0, JSONObject(patch.body.readUtf8()).getJSONArray("objects").length())
            server.enqueue(MockResponse().setResponseCode(500))
            assertThrows(IOException::class.java) { runBlocking { backend.synchronize(null) } }
            server.enqueue(MockResponse().setResponseCode(401))
            assertThrows(LoginRequired::class.java) { runBlocking { backend.synchronize(null) } }
            server.enqueue(MockResponse().setBody("""{"objects":[{}],"revision":1}"""))
            assertThrows(IOException::class.java) { runBlocking { backend.synchronize(null) } }
            assertEquals(5, server.requestCount)
        }
    }
}
