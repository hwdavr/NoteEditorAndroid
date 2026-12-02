package com.example.notesapp

import com.example.notesapp.data.auth.remote.Auth0TokenRenewer
import com.example.notesapp.data.auth.remote.RenewalException
import com.example.notesapp.data.auth.remote.RenewedCredentials
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject

// Scripted refresh-grant seam. The default script throws, so a test that did not expect a renewal fails loudly.
class ScriptedAuth0Renewer(
    private val script: suspend (String) -> RenewedCredentials = {
        throw IllegalStateException("Renewal was not scripted for this test")
    }
) : Auth0TokenRenewer {
    val calls = AtomicInteger(0)
    val refreshTokensSent = CopyOnWriteArrayList<String>()

    override suspend fun renew(refreshToken: String): RenewedCredentials {
        calls.incrementAndGet()
        refreshTokensSent.add(refreshToken)
        return script(refreshToken)
    }

    companion object {
        // A renewalResponses case of notes-authenticated-titles.json, mapped with the Auth0RefreshTokenRenewer contract.
        fun fromScenario(key: String): suspend (String) -> RenewedCredentials {
            val response = sharedScenario("notes-authenticated-titles.json")
                .getJSONObject("renewalResponses")
                .getJSONObject(key)
            val status = response.getInt("status")
            val body = response.getJSONObject("body")
            return { _ -> renewalFromResponse(status, body) }
        }
    }
}

// Blank optional values are omitted; 400-403 is a definitive rejection; anything else is temporary.
fun renewalFromResponse(status: Int, body: JSONObject): RenewedCredentials = when (status) {
    in 200..299 -> RenewedCredentials(
        accessToken = body.getString("access_token"),
        refreshToken = body.optString("refresh_token").takeIf { it.isNotBlank() },
        idToken = body.optString("id_token").takeIf { it.isNotBlank() },
        expiresAtMillis = null
    )
    in 400..403 -> throw RenewalException.Rejected()
    else -> throw RenewalException.Temporary()
}

// Shared JSON contract, read from the repository root (Gradle runs unit tests from android/app).
fun sharedScenario(name: String): JSONObject = JSONObject(File("../../sharedContracts/test-scenarios/$name").readText())
