package com.example.notesapp.data.notes.local.editor

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import com.example.notesapp.domain.notes.editor.DraftAccountIdentity
import com.example.notesapp.domain.notes.editor.DraftEntry
import com.example.notesapp.domain.notes.editor.DraftFailure
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.DraftStoreException
import com.example.notesapp.domain.notes.editor.EditorDraft
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val KEY_ALIAS = "notesapp_editor_draft_v1"
private const val KEYSTORE = "AndroidKeyStore"
private const val FORMAT: Byte = 1
private const val IV_SIZE = 12
private const val TAG_BITS = 128
private const val MAX_RECORD_BYTES = 4 * 1024 * 1024
private const val MAX_CONTAINER_BYTES = 16 * 1024 * 1024
private const val MAX_RECORDS = 1024
private const val MAX_ID_LENGTH = 1024

// Marks a container entry as a conflict draft in local history; history is retained and never listed.
private const val HISTORY = "history"

private class Container(val records: LinkedHashMap<String, EditorDraft>, val history: MutableList<JSONObject>)

/** Account containers are atomically replaced; each record also authenticates its own identity. */
@Singleton
class AndroidDraftStore @Inject constructor(
    @ApplicationContext context: Context,
    private val account: VerifiedDraftAccount
) : DraftStore {
    private val directory = File(context.noBackupFilesDir, "editor-drafts-v2")
    private val mutex = Mutex()

    override suspend fun list(identity: DraftAccountIdentity): List<DraftEntry> = operation(identity) { subject, file ->
        read(subject, file).records.map { (id, draft) -> DraftEntry(id, draft) }
    }

    override suspend fun load(identity: DraftAccountIdentity, recordId: String): EditorDraft? = operation(
        identity
    ) { subject, file ->
        validateId(recordId)
        read(subject, file).records[recordId]
    }

    override suspend fun persist(identity: DraftAccountIdentity, recordId: String, draft: EditorDraft) = operation(
        identity
    ) { subject, file ->
        validateId(recordId)
        if (draft.generation < 0) invalidInput()
        val container = read(subject, file)
        val records = container.records
        val existing = records[recordId]
        if (existing != null && existing.generation >= draft.generation) {
            if (existing == draft) {
                return@operation
            }
            invalidInput()
        }
        if (existing == null && records.size >= MAX_RECORDS) invalidInput()
        records[recordId] = draft
        write(subject, file, container)
    }

    override suspend fun archiveKept(identity: DraftAccountIdentity, recordId: String) = operation(
        identity
    ) { subject, file ->
        validateId(recordId)
        val container = read(subject, file)
        val draft = container.records[recordId]
        val kept = draft?.sync?.kept ?: return@operation
        val plain = JSONObject().put("title", kept.title).put("body", kept.body)
        container.history.add(seal(subject, recordId, plain).put(HISTORY, true))
        container.records[recordId] =
            EditorDraft(draft.title, draft.body, draft.generation, draft.sync.copy(kept = null))
        write(subject, file, container)
    }

    override suspend fun delete(identity: DraftAccountIdentity, recordId: String, generation: Long): Boolean =
        operation(
            identity
        ) { subject, file ->
            validateId(recordId)
            val container = read(subject, file)
            if (container.records[recordId]?.generation != generation) return@operation false
            container.records.remove(recordId)
            write(subject, file, container)
            true
        }

    private suspend fun <T> operation(identity: DraftAccountIdentity, block: (String, AtomicFile) -> T): T =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (identity.subject.isBlank() || identity.subject.length > MAX_ID_LENGTH || identity.generation < 0) {
                    invalidInput()
                }
                if (account.currentIdentity() != identity) throw DraftStoreException(DraftFailure.SESSION_CHANGED)
                try {
                    val file = AtomicFile(File(directory, name(identity.subject)))
                    val result = block(identity.subject, file)
                    if (account.currentIdentity() != identity) throw DraftStoreException(DraftFailure.SESSION_CHANGED)
                    result
                } catch (error: Exception) {
                    val failure = when (error) {
                        is DraftStoreException -> throw error
                        is AEADBadTagException, is JSONException, is IllegalArgumentException -> DraftFailure.CORRUPT
                        is GeneralSecurityException -> DraftFailure.KEY_UNAVAILABLE
                        is IOException -> DraftFailure.STORAGE
                        else -> throw error
                    }
                    throw DraftStoreException(failure)
                }
            }
        }

    private fun corrupt(): Nothing = throw DraftStoreException(DraftFailure.CORRUPT)

    private fun invalidInput(): Nothing = throw DraftStoreException(DraftFailure.INVALID_INPUT)

    private fun validateId(recordId: String) {
        if (recordId.isBlank() || recordId.length > MAX_ID_LENGTH) invalidInput()
    }

    private fun read(subject: String, file: AtomicFile): Container {
        val backup = File(file.baseFile.path + ".bak")
        if (!file.baseFile.exists() && !backup.exists()) return Container(linkedMapOf(), mutableListOf())
        if ((if (backup.exists()) backup else file.baseFile).length() > MAX_CONTAINER_BYTES) {
            corrupt()
        }
        val plain = decrypt(subject, "", file.readFully(), MAX_CONTAINER_BYTES)
        val array = JSONArray(String(plain, Charsets.UTF_8))
        val history = mutableListOf<JSONObject>()
        val records = linkedMapOf<String, EditorDraft>()
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            if (item.optBoolean(HISTORY)) {
                history.add(item)
                continue
            }
            val id = item.getString("id")
            if (id.isBlank() || id.length > MAX_ID_LENGTH || records.containsKey(id)) {
                corrupt()
            }
            val bytes = Base64.decode(item.getString("payload"), Base64.NO_WRAP)
            val record = JSONObject(String(decrypt(subject, id, bytes, MAX_RECORD_BYTES + 64), Charsets.UTF_8))
            val generation = record.getLong("generation")
            if (generation < 0) corrupt()
            records[id] = EditorDraft(
                record.getString("title"),
                record.getString("body"),
                generation,
                DraftSyncJson.read(record)
            )
        }
        if (records.size > MAX_RECORDS) corrupt()
        return Container(records, history)
    }

    private fun seal(subject: String, id: String, record: JSONObject): JSONObject {
        val plain = record.toString().toByteArray(Charsets.UTF_8)
        if (plain.size > MAX_RECORD_BYTES) invalidInput()
        val payload = Base64.encodeToString(encrypt(subject, id, plain), Base64.NO_WRAP)
        return JSONObject().put("id", id).put("payload", payload)
    }

    private fun write(subject: String, file: AtomicFile, container: Container) {
        val array = JSONArray()
        container.history.forEach { array.put(it) }
        container.records.forEach { (id, draft) ->
            val record = JSONObject().put("title", draft.title).put("body", draft.body)
                .put("generation", draft.generation)
            array.put(seal(subject, id, DraftSyncJson.write(record, draft.sync)))
        }
        val plain = array.toString().toByteArray(Charsets.UTF_8)
        if (plain.size > MAX_CONTAINER_BYTES - 64) invalidInput()
        val payload = encrypt(subject, "", plain)
        if (!directory.exists() && !directory.mkdirs() && !directory.isDirectory) {
            throw DraftStoreException(DraftFailure.STORAGE)
        }
        val stream = file.startWrite()
        try {
            stream.write(payload)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    private fun encrypt(subject: String, id: String, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        cipher.updateAAD(aad(subject, id))
        return byteArrayOf(FORMAT) + cipher.iv + cipher.doFinal(plain)
    }

    private fun decrypt(subject: String, id: String, bytes: ByteArray, maxBytes: Int): ByteArray {
        if (bytes.size < 1 + IV_SIZE + TAG_BITS / 8 || bytes.size > maxBytes || bytes[0] != FORMAT) {
            corrupt()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(TAG_BITS, bytes, 1, IV_SIZE))
        cipher.updateAAD(aad(subject, id))
        return cipher.doFinal(bytes, 1 + IV_SIZE, bytes.size - 1 - IV_SIZE)
    }

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) throw DraftStoreException(DraftFailure.KEY_UNAVAILABLE)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    private fun aad(subject: String, recordId: String): ByteArray = ByteArrayOutputStream().use { bytes ->
        DataOutputStream(bytes).use { data ->
            data.writeByte(FORMAT.toInt())
            data.writeUTF(subject)
            data.writeUTF(recordId)
        }
        bytes.toByteArray()
    }

    private fun name(subject: String): String = MessageDigest.getInstance("SHA-256")
        .digest(aad(subject, "")).joinToString("") { "%02x".format(it) }
}
