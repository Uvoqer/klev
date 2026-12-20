package ru.klev.diary

import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import java.io.IOException
import java.util.UUID
import okhttp3.OkHttpClient
import org.json.JSONException
import org.json.JSONObject
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*
import ru.klev.core.*

private const val REVISION = "X-Last-Known-Revision"

data class RemoteTrip(
    val id: String,
    val payload: JsonElement,
    @SerializedName("created_at") val created: Long,
    @SerializedName("changed_at") val changed: Long,
    @SerializedName("last_updated_by") val device: String
)

data class Snapshot(val objects: List<RemoteTrip>?, val revision: Long?)
data class Single(@SerializedName("object") val item: RemoteTrip?, val revision: Long)
data class Batch(val objects: List<RemoteTrip>)
data class Decision(val id: String, val action: String, @SerializedName("object") val item: RemoteTrip?)
data class Patch(val results: List<Decision>?, val revision: Long?)

interface CourseApi {
    @GET("objects") suspend fun all(): Snapshot
    @GET("objects/{id}") suspend fun get(@Path("id") id: String): Single
    @POST("objects") suspend fun create(@Header(REVISION) revision: Long, @Body trip: RemoteTrip): Single
    @PUT("objects/{id}") suspend fun update(@Path("id") id: String, @Header(REVISION) revision: Long,
                                           @Body trip: RemoteTrip): Single
    @DELETE("objects/{id}") suspend fun delete(@Path("id") id: String, @Header(REVISION) revision: Long): Single
    @PATCH("objects") suspend fun patch(@Header(REVISION) revision: Long, @Body batch: Batch): Patch
}

enum class Scheme { Bearer, OAuth }

fun courseApi(scheme: Scheme, token: String, url: String = "https://hive.mrdekk.ru/todo/",
              failPercent: Int = 0): CourseApi {
    require(token.isNotBlank() && token.all { it.code in 33..126 })
    require(failPercent in 0..100)
    val client = OkHttpClient.Builder()
        .followRedirects(false)
        .addInterceptor { chain ->
            val request = chain.request().newBuilder()
                .header("Authorization", scheme.name + " " + token)
            if (failPercent > 0) request.header("X-Generate-Fails", failPercent.toString())
            chain.proceed(request.build())
        }.build()
    return Retrofit.Builder().baseUrl(url).client(client)
        .addConverterFactory(GsonConverterFactory.create()).build().create(CourseApi::class.java)
}

private fun invalid(): Nothing = throw IOException("Unexpected course response")

private fun RemoteTrip.domain(): FishingTrip {
    val trip = FishingTrip.parse(JSONObject(payload.toString())) ?: invalid()
    if (trip.uid.toString() != id || created <= 0 || changed < created || device.isBlank()) invalid()
    return trip
}

class CourseBackend(private val api: CourseApi, private val device: UUID) : Backend {
    private var revision: Long = 0

    override suspend fun synchronize(change: Change?): List<FishingTrip> {
        for (attempt in 0..1) {
            try {
                return merge(change)
            } catch (e: HttpException) {
                if (e.code() == 401 || e.code() == 403) throw LoginRequired()
                val conflict = e.code() == 400 && e.response()?.errorBody()?.string()
                    ?.contains("unsynchronizedData") == true
                if (!conflict || attempt == 1) throw IOException("HTTP " + e.code(), e)
            } catch (e: JsonParseException) {
                throw IOException("Invalid response", e)
            } catch (e: JSONException) {
                throw IOException("Invalid payload", e)
            } catch (e: IllegalStateException) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                throw IOException("Invalid response shape", e)
            } catch (e: NullPointerException) {
                // Gson can populate nominally non-null DTO fields with null.
                throw IOException("Missing response field", e)
            }
        }
        invalid()
    }

    private suspend fun merge(change: Change?): List<FishingTrip> {
        // PATCH treats omissions as deletions. Start with a complete, validated GET on every retry.
        val current = api.all()
        revision = current.revision?.takeIf { it >= 0 } ?: invalid()
        val remote = current.objects ?: invalid()
        remote.forEach { it.domain() }
        val byId = remote.associateByTo(linkedMapOf()) { it.id }
        if (byId.size != remote.size) invalid()
        when (change) {
            is Change.Put -> {
                val id = change.trip.uid.toString()
                val prior = byId[id]
                val timestamp = if (prior?.device == device.toString() && prior.domain() != change.trip)
                    maxOf(change.time, prior.changed + 1) else change.time
                byId[id] = RemoteTrip(id, JsonParser.parseString(change.trip.json.toString()),
                    prior?.created ?: timestamp, timestamp, device.toString())
            }
            is Change.Remove -> byId.remove(change.uid.toString())
            null -> Unit
        }
        val response = api.patch(revision, Batch(byId.values.toList()))
        revision = response.revision?.takeIf { it >= revision } ?: invalid()
        val results = response.results ?: invalid()
        val ids = results.map { it.id }.toSet()
        if (ids.size != results.size || !ids.containsAll(byId.keys)) invalid()
        return results.mapNotNull { result ->
            if (result.item != null && result.item.id != result.id) invalid()
            when (result.action) {
                "removed" -> null
                "kept" -> result.item?.domain()
                "added", "updated" -> result.item?.domain() ?: invalid()
                else -> invalid()
            }
        }
    }
}
