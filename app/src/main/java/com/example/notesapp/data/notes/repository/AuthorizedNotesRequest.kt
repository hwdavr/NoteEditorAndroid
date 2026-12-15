package com.example.notesapp.data.notes.repository

import android.util.Log
import com.example.notesapp.data.notes.remote.NotesConfigurationException
import com.example.notesapp.domain.auth.repository.AccessSnapshot
import com.example.notesapp.domain.auth.repository.ProtectedRequestSession
import com.example.notesapp.domain.auth.repository.RenewalResult
import com.squareup.moshi.JsonDataException
import java.io.IOException
import retrofit2.HttpException

private const val HTTP_UNAUTHORIZED = 401

internal class AuthorizedNotesRequest(private val session: ProtectedRequestSession, private val tag: String) {
    // An answer from a session that ended or changed while the request ran is discarded.
    suspend fun <T> authorized(generation: Long, what: String, request: suspend (String) -> T): Call<T> {
        var access = session.currentAccess()?.takeIf { it.generation == generation }
        var renewed = false
        var result: Call<T>? = if (access == null) Call.SessionEnded else null
        while (result == null) {
            when (val outcome = send(checkNotNull(access), what, request)) {
                is Outcome.Answer -> result = if (session.currentAccess()?.generation == generation) {
                    Call.Answer(outcome.value)
                } else {
                    Call.SessionEnded
                }
                Outcome.Failed -> result = Call.Failed
                is Outcome.Rejected -> {
                    if (renewed) {
                        Log.w(tag, "$what retried request rejected again for generation $generation")
                        session.reject(outcome.sent)
                        result = Call.SessionEnded
                    } else {
                        when (val renewal = session.renew(outcome.sent)) {
                            is RenewalResult.Renewed -> access = renewal.snapshot
                            RenewalResult.SignInRequired, RenewalResult.SessionEnded -> result = Call.SessionEnded
                            RenewalResult.Unavailable -> result = Call.Failed
                        }
                        renewed = true
                    }
                }
            }
        }
        return result
    }

    private suspend fun <T> send(access: AccessSnapshot, what: String, request: suspend (String) -> T): Outcome<T> =
        try {
            Outcome.Answer(request("Bearer ${access.accessToken}"))
        } catch (error: NotesConfigurationException) {
            Log.e(tag, "$what request not sent: ${error.message}")
            Outcome.Failed
        } catch (error: HttpException) {
            httpFailure(access, what, error)
        } catch (error: IOException) {
            failure(what, "request failed", error)
        } catch (error: JsonDataException) {
            failure(what, "response could not be decoded", error)
        }

    private fun httpFailure(access: AccessSnapshot, what: String, error: HttpException): Outcome<Nothing> {
        if (error.code() == HTTP_UNAUTHORIZED) return Outcome.Rejected(access)
        Log.w(tag, "$what request failed with HTTP ${error.code()}")
        return Outcome.Failed
    }

    private fun failure(what: String, reason: String, error: Exception): Outcome<Nothing> {
        Log.w(tag, "$what $reason: ${error.javaClass.simpleName}")
        return Outcome.Failed
    }

    sealed interface Call<out T> {
        data class Answer<T>(val value: T) : Call<T>

        data object Failed : Call<Nothing>

        data object SessionEnded : Call<Nothing>
    }

    private sealed interface Outcome<out T> {
        data class Answer<T>(val value: T) : Outcome<T>

        data object Failed : Outcome<Nothing>

        data class Rejected(val sent: AccessSnapshot) : Outcome<Nothing>
    }
}
