package com.example.notesapp

import androidx.test.core.app.ApplicationProvider
import com.example.notesapp.data.auth.local.AndroidSessionStore
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.Session
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val SESSION_FILE = "session_v1.bin"
private const val KEY_ALIAS = "notesapp_session_key_v1"

// Keystore services remain isolated to this JVM test. The session store itself still uses Android's production
// KeyStore, KeyGenerator and Cipher APIs; emulator journeys exercise the device-backed AndroidKeyStore boundary.
private object TestKeyEntries {
    val values = ConcurrentHashMap<String, SecretKey>()
}

public class InMemoryAndroidKeyStoreProvider : Provider("AndroidKeyStore", 1.0, "In-memory test keystore") {
    init {
        put("KeyStore.AndroidKeyStore", InMemoryAndroidKeyStoreSpi::class.java.name)
        put("KeyGenerator.AES", InMemoryAndroidKeyGeneratorSpi::class.java.name)
    }
}

public class InMemoryAndroidKeyStoreSpi : KeyStoreSpi() {
    override fun engineGetKey(alias: String, password: CharArray?): Key? = TestKeyEntries.values[alias]

    override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null

    override fun engineGetCertificate(alias: String): Certificate? = null

    override fun engineGetCreationDate(alias: String): Date? {
        return if (TestKeyEntries.values.containsKey(alias)) Date(0) else null
    }

    override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<out Certificate>?) {
        if (key is SecretKey) TestKeyEntries.values[alias] = key
    }

    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<out Certificate>?) = Unit

    override fun engineSetCertificateEntry(alias: String, certificate: Certificate) = Unit

    override fun engineDeleteEntry(alias: String) {
        TestKeyEntries.values.remove(alias)
    }

    override fun engineAliases(): Enumeration<String> = Collections.enumeration(TestKeyEntries.values.keys)

    override fun engineContainsAlias(alias: String): Boolean = TestKeyEntries.values.containsKey(alias)

    override fun engineSize(): Int = TestKeyEntries.values.size

    override fun engineIsKeyEntry(alias: String): Boolean = TestKeyEntries.values.containsKey(alias)

    override fun engineIsCertificateEntry(alias: String): Boolean = false

    override fun engineGetCertificateAlias(certificate: Certificate): String? = null

    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit

    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
}

public class InMemoryAndroidKeyGeneratorSpi : KeyGeneratorSpi() {
    override fun engineInit(random: SecureRandom?) = Unit

    override fun engineInit(params: java.security.spec.AlgorithmParameterSpec?, random: SecureRandom?) = Unit

    override fun engineInit(keysize: Int, random: SecureRandom?) = Unit

    override fun engineGenerateKey(): SecretKey {
        val key = KeyGenerator.getInstance("AES", "SunJCE").apply { init(256) }.generateKey()
        TestKeyEntries.values[KEY_ALIAS] = key
        return key
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidSessionStoreCoverageTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val file = File(context.noBackupFilesDir, SESSION_FILE)
    private val store = AndroidSessionStore(context)

    @Before
    fun clearTestState() {
        file.delete()
        TestKeyEntries.values.clear()
    }

    @Test
    fun readWithoutAStoredSessionReturnsNull() = runBlocking {
        assertNull(store.read())
    }

    @Test
    fun writeAndReadRoundTripCredentialsAndProfile() = runBlocking {
        val original = Session(
            subject = "fixture|account-one",
            generation = 9L,
            accessToken = "fixture-access-token",
            refreshToken = "fixture-refresh-token",
            idToken = "fixture-id-token",
            expiresAtMillis = 1_800_000_000_000L,
            profile = AccountProfile("Alex Morgan", "alex@example.test")
        )

        store.write(original)

        assertEquals(original.copy(generation = 0L), store.read())
        assertTrue(file.exists())
    }

    @Test
    fun clearRemovesTheStoredSession() = runBlocking {
        store.write(session())

        store.clear()

        assertNull(store.read())
        assertTrue(!file.exists())
    }

    @Test
    fun readDiscardsUnsupportedFormat() = runBlocking {
        file.writeBytes(byteArrayOf(0))

        assertNull(store.read())
        assertTrue(!file.exists())
    }

    @Test
    fun readDiscardsTamperedCiphertext() = runBlocking {
        store.write(session())
        val tampered = file.readBytes().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        file.writeBytes(tampered)

        assertNull(store.read())
        assertTrue(!file.exists())
    }

    @Test
    fun readDiscardsAuthenticatedButMalformedJson() = runBlocking {
        store.write(session())
        val encrypt = AndroidSessionStore::class.java.getDeclaredMethod("encrypt", ByteArray::class.java).apply {
            isAccessible = true
        }
        file.writeBytes(encrypt.invoke(store, "not-json".toByteArray(Charsets.UTF_8)) as ByteArray)

        assertNull(store.read())
        assertTrue(!file.exists())
    }

    @Test
    fun readDiscardsIncompleteSessionRecords() = runBlocking {
        store.write(session())
        val encrypt = AndroidSessionStore::class.java.getDeclaredMethod("encrypt", ByteArray::class.java).apply {
            isAccessible = true
        }
        val incomplete = """{"subject":" ","accessToken":"token"}""".toByteArray(Charsets.UTF_8)
        file.writeBytes(encrypt.invoke(store, incomplete) as ByteArray)

        assertNull(store.read())
        assertTrue(!file.exists())
    }

    private fun session() = Session(
        subject = "fixture|account-one",
        generation = 4L,
        accessToken = "fixture-access-token",
        refreshToken = null,
        idToken = null,
        expiresAtMillis = null,
        profile = AccountProfile(null, null)
    )

    companion object {
        private var previousProvider: Provider? = null

        @BeforeClass
        @JvmStatic
        fun installKeystoreProvider() {
            previousProvider = Security.getProvider("AndroidKeyStore")
            Security.removeProvider("AndroidKeyStore")
            Security.insertProviderAt(InMemoryAndroidKeyStoreProvider(), 1)
        }

        @AfterClass
        @JvmStatic
        fun restoreKeystoreProvider() {
            Security.removeProvider("AndroidKeyStore")
            previousProvider?.let { Security.insertProviderAt(it, 1) }
        }
    }
}
