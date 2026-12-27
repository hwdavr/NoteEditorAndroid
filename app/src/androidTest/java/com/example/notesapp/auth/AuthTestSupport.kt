package com.example.notesapp.auth

import androidx.test.platform.app.InstrumentationRegistry
import com.example.notesapp.FixtureAuth0TokenRenewer
import com.example.notesapp.data.auth.local.AndroidSessionStore
import com.example.notesapp.data.auth.local.SessionStore
import com.example.notesapp.data.auth.remote.Auth0Gateway
import com.example.notesapp.data.auth.remote.Auth0TokenRenewer
import com.example.notesapp.data.auth.remote.AuthGatewayException
import com.example.notesapp.data.auth.repository.DefaultSessionRepository
import com.example.notesapp.data.highlight.SandboxCodeHighlighter
import com.example.notesapp.data.notes.local.editor.AndroidDraftStore
import com.example.notesapp.data.notes.mapper.NoteContentJsonCodec
import com.example.notesapp.data.notes.repository.DefaultCollectionsRepository
import com.example.notesapp.data.notes.repository.DefaultEditorNoteRepository
import com.example.notesapp.data.notes.repository.DefaultItemActionsRepository
import com.example.notesapp.data.notes.repository.DefaultNoteSyncRepository
import com.example.notesapp.data.notes.repository.DefaultNoteTitleRepository
import com.example.notesapp.data.theme.SharedPreferencesThemeRepository
import com.example.notesapp.di.AuthBindingsModule
import com.example.notesapp.domain.auth.model.AccountProfile
import com.example.notesapp.domain.auth.model.Session
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.SessionRepository
import com.example.notesapp.domain.notes.editor.DraftStore
import com.example.notesapp.domain.notes.editor.NoteContentCodec
import com.example.notesapp.domain.notes.editor.VerifiedDraftAccount
import com.example.notesapp.domain.notes.editor.highlight.CodeHighlighter
import com.example.notesapp.domain.notes.repository.CollectionsRepository
import com.example.notesapp.domain.notes.repository.EditorNoteRepository
import com.example.notesapp.domain.notes.repository.HomePreviewRepository
import com.example.notesapp.domain.notes.repository.ItemActionsRepository
import com.example.notesapp.domain.notes.repository.NoteSyncRepository
import com.example.notesapp.domain.notes.repository.NoteTitleRepository
import com.example.notesapp.domain.theme.ThemeRepository
import com.example.notesapp.failingDraftStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

// Where the pre-launch session lives: the in-memory fake, or the shipping AndroidKeyStore-backed store.
enum class SessionStorage { MEMORY, DEVICE }

// Seeds the session before the activity under test launches. `grant` names a case in auth0-token-grants.json.
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
annotation class InitialAccount(
    val grant: String,
    val storage: SessionStorage = SessionStorage.MEMORY,
    val subject: String = ""
)

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION)
annotation class RetainEditorDrafts

// Test-only: backs an unseeded test with the shipping AndroidKeyStore-backed store instead of the in-memory fake.
// The record is cleared before and after the test, so a read-back can only see what this test committed.
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
annotation class DeviceSessionStore

// Hilt replaces only the browser gateway and the store seam; repositories, ViewModels and screens are production code.
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AuthBindingsModule::class])
abstract class FakeAuthBindingsModule {
    @Binds
    @Singleton
    abstract fun bindSessionRepository(repository: DefaultSessionRepository): SessionRepository

    @Binds
    @Singleton
    abstract fun bindAuth0Gateway(gateway: FakeAuth0Gateway): Auth0Gateway

    @Binds
    @Singleton
    abstract fun bindSessionStore(store: SwitchableSessionStore): SessionStore

    // The replaced AuthBindingsModule also carried these; the Notes and renewal bindings must be restated here.
    @Binds
    abstract fun bindProtectedRequestSession(repository: DefaultSessionRepository): ProtectedRequestSession

    @Binds
    abstract fun bindVerifiedDraftAccount(repository: DefaultSessionRepository): VerifiedDraftAccount

    @Binds
    @Singleton
    abstract fun bindTokenRenewer(renewer: FixtureAuth0TokenRenewer): Auth0TokenRenewer

    @Binds
    @Singleton
    abstract fun bindNoteTitleRepository(repository: DefaultNoteTitleRepository): NoteTitleRepository

    @Binds
    @Singleton
    abstract fun bindHomePreviewRepository(repository: DefaultNoteTitleRepository): HomePreviewRepository

    @Binds
    @Singleton
    abstract fun bindCollectionsRepository(repository: DefaultCollectionsRepository): CollectionsRepository

    @Binds
    @Singleton
    abstract fun bindEditorNoteRepository(repository: DefaultEditorNoteRepository): EditorNoteRepository

    @Binds
    @Singleton
    abstract fun bindItemActionsRepository(repository: DefaultItemActionsRepository): ItemActionsRepository

    @Binds
    @Singleton
    abstract fun bindThemeRepository(repository: SharedPreferencesThemeRepository): ThemeRepository

    @Binds
    abstract fun bindNoteContentCodec(codec: NoteContentJsonCodec): NoteContentCodec

    @Binds
    abstract fun bindCodeHighlighter(highlighter: SandboxCodeHighlighter): CodeHighlighter

    @Binds
    @Singleton
    abstract fun bindNoteSyncRepository(repository: DefaultNoteSyncRepository): NoteSyncRepository

    companion object {
        @Provides
        @Singleton
        fun provideDraftStore(store: AndroidDraftStore): DraftStore = failingDraftStore(store)
    }
}

// Stands in for the hosted Auth0 browser; behavior is built from the shared JSON scenarios.
@Singleton
class FakeAuth0Gateway @Inject constructor() : Auth0Gateway {
    @Volatile
    var loginBehavior: suspend () -> Session = { throw AuthGatewayException.Failed() }

    @Volatile
    var logoutBehavior: suspend () -> Unit = {}

    val loginCalls = AtomicInteger(0)
    val logoutCalls = AtomicInteger(0)

    override suspend fun login(): Session {
        loginCalls.incrementAndGet()
        return loginBehavior()
    }

    override suspend fun logout() {
        logoutCalls.incrementAndGet()
        logoutBehavior()
    }
}

// The pre-launch seed requested by @InitialAccount. The rule publishes it before the activity launches; the store
// reads it on first use, which is after Hilt injection and before the session restore that consumes it.
object InitialAccountSeed {
    @Volatile
    var account: InitialAccount? = null

    @Volatile
    var deviceStore: Boolean = false
}

// Delegates to an in-memory fake seeded from the requested account, or to the shipping AndroidKeyStore store for
// DEVICE seeds. The delegate is chosen once per test component, so each test starts from its own seed.
@Singleton
class SwitchableSessionStore @Inject constructor() : SessionStore {
    @Volatile
    private var delegate: SessionStore? = null

    private fun active(): SessionStore = delegate ?: synchronized(this) {
        delegate ?: chooseDelegate().also { delegate = it }
    }

    private fun chooseDelegate(): SessionStore {
        val account = InitialAccountSeed.account
            ?: return if (InitialAccountSeed.deviceStore) {
                AndroidSessionStore(targetContext())
            } else {
                InMemorySessionStore()
            }
        return when (account.storage) {
            SessionStorage.MEMORY -> InMemorySessionStore(seeded(account))
            SessionStorage.DEVICE -> AndroidSessionStore(targetContext())
        }
    }

    override suspend fun read(): Session? = active().read()

    override suspend fun write(session: Session) {
        active().write(session)
    }

    override suspend fun clear() {
        active().clear()
    }
}

private fun seeded(account: InitialAccount): Session {
    val grant = Auth0Scenarios.load("auth0-token-grants.json").case(account.grant)
    return Auth0Scenarios.session(grant).let { session ->
        if (account.subject.isBlank()) session else session.copy(subject = account.subject)
    }
}

class InMemorySessionStore(initial: Session? = null) : SessionStore {
    @Volatile
    var current: Session? = initial

    override suspend fun read(): Session? = current

    override suspend fun write(session: Session) {
        current = session
    }

    override suspend fun clear() {
        current = null
    }
}

// Publishes @InitialAccount before the activity-launching rule runs. DEVICE seeds are written to the shipping store
// here, so restore reads the real AndroidKeyStore-backed record; the record is removed after the test. Hilt field
// injection is requested explicitly here: the automatic injection did not reach the test instance in this setup.
class InitialAccountRule(private val hilt: HiltAndroidRule) : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            hilt.inject()
            val retainEditorDrafts = description.getAnnotation(RetainEditorDrafts::class.java) != null
            if (!retainEditorDrafts) clearEditorDrafts()
            val account = description.getAnnotation(InitialAccount::class.java)
                ?: description.testClass?.getAnnotation(InitialAccount::class.java)
            val useDeviceStore = description.getAnnotation(DeviceSessionStore::class.java) != null
            InitialAccountSeed.account = account
            InitialAccountSeed.deviceStore = useDeviceStore
            if (account?.storage == SessionStorage.DEVICE) {
                seedDeviceStore(account)
            } else if (useDeviceStore) {
                runBlocking { deviceStore().clear() }
            }
            try {
                base.evaluate()
            } finally {
                InitialAccountSeed.account = null
                InitialAccountSeed.deviceStore = false
                if (!retainEditorDrafts) clearEditorDrafts()
                if (!retainEditorDrafts && (account?.storage == SessionStorage.DEVICE || useDeviceStore)) {
                    runBlocking { deviceStore().clear() }
                }
            }
        }
    }

    private fun seedDeviceStore(account: InitialAccount) {
        runBlocking {
            val device = deviceStore()
            device.clear()
            device.write(seeded(account))
        }
    }

    private fun deviceStore() = AndroidSessionStore(targetContext())

    private fun clearEditorDrafts() {
        targetContext().noBackupFilesDir.resolve("editor-drafts-v2").deleteRecursively()
    }
}

fun targetContext() = InstrumentationRegistry.getInstrumentation().targetContext

fun JSONObject.case(id: String): JSONObject = getJSONObject("cases").getJSONObject(id)

fun JSONObject.nullableString(key: String): String? = if (isNull(key)) null else getString(key)

object Auth0Scenarios {
    // Scenario files are packaged into the test APK from sharedContracts/test-scenarios.
    fun load(name: String): JSONObject {
        val text = InstrumentationRegistry.getInstrumentation().context.assets.open(name)
            .bufferedReader().use { it.readText() }
        return JSONObject(text)
    }

    fun session(grant: JSONObject): Session {
        val tokens = grant.getJSONObject("tokens")
        val profile = grant.getJSONObject("profile")
        return Session(
            subject = grant.getString("subject"),
            generation = 0L,
            accessToken = tokens.getString("accessToken"),
            refreshToken = tokens.nullableString("refreshToken"),
            idToken = tokens.nullableString("idToken"),
            expiresAtMillis = null,
            profile = AccountProfile.sanitized(profile.nullableString("name"), profile.nullableString("email"))
        )
    }

    fun hostedLogin(authorization: JSONObject, caseId: String, grants: JSONObject): suspend () -> Session {
        val hosted = authorization.case(caseId)
        return when (val result = hosted.getString("hostedResult")) {
            "success" -> suspend { session(grants.case(hosted.getString("grant"))) }
            "cancelled" -> suspend { throw AuthGatewayException.Cancelled() }
            "failed" -> suspend { throw AuthGatewayException.Failed() }
            else -> error("Unsupported hostedResult '$result' in $caseId")
        }
    }

    fun hostedLogout(logout: JSONObject, caseId: String): suspend () -> Unit {
        val hosted = logout.case(caseId)
        return when (val result = hosted.getString("hostedLogout")) {
            "success" -> suspend {}
            "failed" -> suspend { throw AuthGatewayException.Failed() }
            else -> error("Unsupported hostedLogout '$result' in $caseId")
        }
    }
}
