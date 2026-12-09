package com.example.notesapp.data.notes.remote

import android.util.Log
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

private const val TAG = "NotesApp/NotesService"
private const val TIMEOUT_SECONDS = 20L
private const val PLACEHOLDER_HOST = "YOUR_NOTES_API_HOST"
private val HOST_PATTERN = Regex("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?(:[0-9]{1,5})?")

// Bare host name of the HTTPS Notes service from build configuration.
data class NotesApiConfig(val host: String)

class NotesConfigurationException(message: String) : IllegalStateException(message)

// The wire shape stays in the data layer; malformed individual items can be discarded by the mapper.
data class NoteItemDto(
    val id: String?,
    val name: String?,
    val type: String? = null,
    val parentId: String? = null,
    val content: String? = null,
    val updatedAt: String? = null,
    val deletedAt: String? = null,
    val accessRole: String? = null,
    val version: Long? = null,
    val isFavorite: Boolean? = null
)

// Body of DELETE /v1/items/{itemID}: the device and the item version this device last synced.
data class DeleteItemRequestDto(val deviceId: String, val lastSyncedVersion: Long)

// Answer to the item removal. Archive is applied only when status is "merged"; "conflict" leaves the item unchanged.
data class MutationResultDto(val status: String?, val item: NoteItemDto?)

// GET /v1/items from sharedContracts/openapi.yaml, authorized with the caller's bearer token.
interface NotesService {
    @GET("v1/items")
    suspend fun listNotes(
        @Header("Authorization") authorization: String,
        @Query("type") type: String? = null
    ): List<NoteItemDto>

    // Every item including archived ones (deletedAt set), for the Folders collections.
    @GET("v1/items")
    suspend fun listAllItems(
        @Header("Authorization") authorization: String,
        @Query("includeDeleted") includeDeleted: Boolean = true
    ): List<NoteItemDto>

    // Archive is the server's item removal: it sets deletedAt on the item and its descendants.
    @HTTP(method = "DELETE", path = "v1/items/{itemID}", hasBody = true)
    suspend fun archiveItem(
        @Header("Authorization") authorization: String,
        @Path("itemID") itemId: String,
        @Body request: DeleteItemRequestDto
    ): MutationResultDto
}

// Validated when the service is first needed, so a missing or malformed host fails loudly at the request.
fun createNotesService(config: NotesApiConfig): NotesService {
    val host = config.host.trim()
    if (host.isEmpty() || host == PLACEHOLDER_HOST || !HOST_PATTERN.matches(host)) {
        val message = "Notes service is not configured: set NOTES_API_HOST (bare host name) in android/local.properties"
        Log.e(TAG, message)
        throw NotesConfigurationException(message)
    }
    val client = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
    val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    return Retrofit.Builder()
        .baseUrl("https://$host/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(NotesService::class.java)
}
