package com.example.notesapp.data.notes.remote

import android.util.Log
import com.squareup.moshi.JsonWriter
import com.squareup.moshi.Moshi
import com.squareup.moshi.ToJson
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.HTTP
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

private const val TAG = "NotesApp/NotesService"
private const val TIMEOUT_SECONDS = 20L
private const val PLACEHOLDER_HOST = "YOUR_NOTES_API_HOST"
private val HOST_PATTERN = Regex("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?(:[0-9]{1,5})?")

// Bare host name of the HTTPS Notes service from build configuration.
data class NotesApiConfig(val host: String)

class NotesConfigurationException(message: String) : IllegalStateException(message)

// accessRole of an item the account may change.
internal const val FULL_ACCESS_ROLE = "full_access"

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
    val isFavorite: Boolean? = null,
    val sortKey: String? = null,
    val isShared: Boolean? = null
)

// Body of DELETE /v1/items/{itemID}: the device and the item version this device last synced.
data class DeleteItemRequestDto(val deviceId: String, val lastSyncedVersion: Long)

// Body of POST /v1/folders. A null parentId is omitted, which creates the folder at the top level.
data class CreateFolderRequestDto(val parentId: String?, val name: String, val sortKey: String, val deviceId: String)

// Body of POST /v1/notes. The Folders tab creates empty notes only.
data class CreateNoteRequestDto(
    val parentId: String?,
    val name: String,
    val content: String,
    val sortKey: String,
    val deviceId: String,
    // A client id makes a repeated create return the existing note.
    val id: String? = null
)

// Body of PATCH /v1/notes/{itemID}: title and body are written together, only at expectedVersion.
data class SaveNoteRequestDto(val name: String, val content: String, val deviceId: String, val expectedVersion: Long)

// Bodies of PATCH /v1/items/{itemID}/favorite, /rename, /content and /move. Each carries the item version this device
// last synced.
data class FavoriteItemRequestDto(val isFavorite: Boolean, val deviceId: String, val lastSyncedVersion: Long)

data class RenameItemRequestDto(val name: String, val deviceId: String, val lastSyncedVersion: Long)

data class UpdateItemContentRequestDto(val content: String, val deviceId: String, val lastSyncedVersion: Long)

// A null parentId is sent explicitly: it moves the item to the top level (see MoveItemRequestAdapter).
data class MoveItemRequestDto(val parentId: String?, val deviceId: String, val lastSyncedVersion: Long)

// Writes parentId as an explicit null, which the server reads as "move to the top level"; every other body keeps
// Moshi's default of omitting nulls.
class MoveItemRequestAdapter {
    @ToJson
    fun toJson(writer: JsonWriter, request: MoveItemRequestDto) {
        val previous = writer.serializeNulls
        writer.serializeNulls = true
        try {
            writer.beginObject()
            writer.name("parentId").value(request.parentId)
            writer.name("deviceId").value(request.deviceId)
            writer.name("lastSyncedVersion").value(request.lastSyncedVersion)
            writer.endObject()
        } finally {
            writer.serializeNulls = previous
        }
    }
}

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

    @POST("v1/folders")
    suspend fun createFolder(
        @Header("Authorization") authorization: String,
        @Body request: CreateFolderRequestDto
    ): NoteItemDto

    @POST("v1/notes")
    suspend fun createNote(
        @Header("Authorization") authorization: String,
        @Body request: CreateNoteRequestDto
    ): NoteItemDto

    @PATCH("v1/notes/{itemID}")
    suspend fun saveNote(
        @Header("Authorization") authorization: String,
        @Path("itemID") itemId: String,
        @Body request: SaveNoteRequestDto
    ): MutationResultDto

    @PATCH("v1/items/{itemID}/favorite")
    suspend fun favoriteItem(
        @Header("Authorization") authorization: String,
        @Path("itemID") itemId: String,
        @Body request: FavoriteItemRequestDto
    ): MutationResultDto

    @PATCH("v1/items/{itemID}/rename")
    suspend fun renameItem(
        @Header("Authorization") authorization: String,
        @Path("itemID") itemId: String,
        @Body request: RenameItemRequestDto
    ): MutationResultDto

    // Note body for a note, description for a folder.
    @PATCH("v1/items/{itemID}/content")
    suspend fun updateItemContent(
        @Header("Authorization") authorization: String,
        @Path("itemID") itemId: String,
        @Body request: UpdateItemContentRequestDto
    ): MutationResultDto

    @PATCH("v1/items/{itemID}/move")
    suspend fun moveItem(
        @Header("Authorization") authorization: String,
        @Path("itemID") itemId: String,
        @Body request: MoveItemRequestDto
    ): MutationResultDto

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
    val moshi = Moshi.Builder().add(MoveItemRequestAdapter()).addLast(KotlinJsonAdapterFactory()).build()
    return Retrofit.Builder()
        .baseUrl("https://$host/")
        .client(client)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
        .create(NotesService::class.java)
}
