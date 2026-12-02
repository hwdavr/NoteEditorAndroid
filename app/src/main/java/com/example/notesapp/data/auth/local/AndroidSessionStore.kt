package com.example.notesapp.data.auth.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Log
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.Session
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private const val TAG = "NotesApp/SessionStore"
private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "notesapp_session_key_v1"
private const val FILE_NAME = "session_v1.bin"
private const val FORMAT_VERSION: Byte = 1
private const val IV_LENGTH = 12
private const val GCM_TAG_BITS = 128
private const val KEY_BITS = 256
private const val TRANSFORMATION = "AES/GCM/NoPadding"

interface SessionStore {
    suspend fun read(): Session?

    @Throws(IOException::class, GeneralSecurityException::class)
    suspend fun write(session: Session)

    @Throws(IOException::class)
    suspend fun clear()
}

// One versioned, AES-GCM encrypted record in no-backup storage; the key never leaves AndroidKeyStore.
@Singleton
class AndroidSessionStore @Inject constructor(@ApplicationContext context: Context) : SessionStore {
    private val file = AtomicFile(File(context.noBackupFilesDir, FILE_NAME))

    override suspend fun read(): Session? = withContext(Dispatchers.IO) {
        if (!file.baseFile.exists()) return@withContext null
        try {
            decode(decrypt(file.readFully()))
        } catch (error: GeneralSecurityException) {
            discard(error)
        } catch (error: IOException) {
            discard(error)
        } catch (error: JSONException) {
            discard(error)
        } catch (error: IllegalArgumentException) {
            discard(error)
        }
    }

    override suspend fun write(session: Session) {
        withContext(Dispatchers.IO) {
            val payload = encrypt(encode(session))
            val stream = file.startWrite()
            try {
                stream.write(payload)
                file.finishWrite(stream)
            } catch (error: IOException) {
                file.failWrite(stream)
                throw error
            }
        }
    }

    override suspend fun clear() {
        withContext(Dispatchers.IO) { file.delete() }
    }

    private fun discard(error: Exception): Session? {
        Log.w(TAG, "Stored session is unreadable (${error.javaClass.simpleName}); discarding it")
        file.delete()
        return null
    }

    private fun encode(session: Session): ByteArray = JSONObject()
        .put("subject", session.subject)
        .put("accessToken", session.accessToken)
        .put("refreshToken", session.refreshToken ?: JSONObject.NULL)
        .put("idToken", session.idToken ?: JSONObject.NULL)
        .put("expiresAt", session.expiresAtMillis ?: JSONObject.NULL)
        .put("name", session.profile.name ?: JSONObject.NULL)
        .put("email", session.profile.email ?: JSONObject.NULL)
        .toString()
        .toByteArray(Charsets.UTF_8)

    private fun decode(bytes: ByteArray): Session {
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        val subject = json.getString("subject")
        val accessToken = json.getString("accessToken")
        require(subject.isNotBlank() && accessToken.isNotBlank()) { "Stored session is incomplete" }
        return Session(
            subject = subject,
            generation = 0L,
            accessToken = accessToken,
            refreshToken = json.optNullableString("refreshToken"),
            idToken = json.optNullableString("idToken"),
            expiresAtMillis = if (json.isNull("expiresAt")) null else json.getLong("expiresAt"),
            profile = AccountProfile.sanitized(json.optNullableString("name"), json.optNullableString("email"))
        )
    }

    private fun JSONObject.optNullableString(name: String): String? = if (isNull(name)) null else getString(name)

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
        return byteArrayOf(FORMAT_VERSION) + cipher.iv + cipher.doFinal(plain)
    }

    private fun decrypt(stored: ByteArray): ByteArray {
        require(stored.size > 1 + IV_LENGTH && stored[0] == FORMAT_VERSION) { "Unsupported session format" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            secretKey(),
            GCMParameterSpec(GCM_TAG_BITS, stored, 1, IV_LENGTH)
        )
        cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
        return cipher.doFinal(stored, 1 + IV_LENGTH, stored.size - 1 - IV_LENGTH)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build()
        )
        return generator.generateKey()
    }
}
