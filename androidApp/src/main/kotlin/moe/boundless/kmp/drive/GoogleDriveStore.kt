package moe.boundless.kmp.drive

import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.feature.backup.drive.DriveAccount
import moe.boundless.feature.backup.drive.DriveFile
import moe.boundless.feature.backup.drive.DriveStore
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Path
import okio.buffer
import okio.sink
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The reader's own Google Drive for the backup, through Google Play services: the consent screen and an access token for the app data
 * folder, which only this app can see, and the Drive REST calls on it. A token is asked for again whenever one is needed, because Play
 * services hands out a fresh one without a screen once the reader has agreed. Only the email and that the reader signed in are kept.
 */
internal class GoogleDriveStore(
    private val context: Context,
) : DriveStore {
    private val prefs = context.getSharedPreferences("google_drive_backup", Context.MODE_PRIVATE)

    // A title of Local Files can be hundreds of megabytes: the call as a whole has no limit, only a stalled connection does.
    private val http =
        OkHttpClient
            .Builder()
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(5, java.util.concurrent.TimeUnit.MINUTES)
            .writeTimeout(5, java.util.concurrent.TimeUnit.MINUTES)
            .build()
    private val request =
        AuthorizationRequest
            .builder()
            .setRequestedScopes(listOf(Scope(DRIVE_APPDATA), Scope("email")))
            .build()

    override val supported: Boolean = true

    override suspend fun account(): DriveAccount? =
        if (prefs.getBoolean(SIGNED_IN, false)) {
            prefs.getString(EMAIL, null)?.let {
                DriveAccount(it)
            }
        } else {
            null
        }

    override suspend fun signIn(): Outcome<DriveAccount> =
        try {
            var result = authorize()
            if (result.hasResolution()) {
                val sender =
                    result.pendingIntent?.intentSender ?: return Outcome.Failure(AppError.Storage("Google sign in could not open."))
                val data = DriveAuthBridge.resolve(sender) ?: return Outcome.Failure(AppError.Storage("Sign in was cancelled."))
                result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            }
            val token = result.accessToken ?: return Outcome.Failure(AppError.Storage("Google did not give access to the backup folder."))
            val email = withContext(Dispatchers.IO) { emailOf(token) } ?: "Google account"
            prefs
                .edit()
                .putBoolean(SIGNED_IN, true)
                .putString(EMAIL, email)
                .apply()
            Outcome.Success(DriveAccount(email))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Outcome.Failure(AppError.Storage(e.message ?: "Signing in to Google did not finish."))
        }

    override suspend fun signOut(): Outcome<Unit> {
        prefs.edit().clear().apply()
        return Outcome.Success(Unit)
    }

    override suspend fun upload(
        local: Path,
        name: String,
    ): Outcome<Unit> =
        call {
            val token = token()
            val id = find(token, name)?.id ?: create(token, name)
            val body = File(local.toString()).asRequestBody(OCTET)
            val req =
                Request
                    .Builder()
                    .url("https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=media")
                    .header("Authorization", "Bearer $token")
                    .patch(body)
                    .build()
            http.newCall(req).execute().use { check(it.code) }
        }

    override suspend fun download(
        name: String,
        into: Path,
    ): Outcome<Unit> =
        call {
            val token = token()
            val file = find(token, name) ?: throw NotThere()
            val req =
                Request
                    .Builder()
                    .url("https://www.googleapis.com/drive/v3/files/${file.id}?alt=media")
                    .header("Authorization", "Bearer $token")
                    .build()
            http.newCall(req).execute().use { response ->
                check(response.code)
                val source = response.body!!.source()
                File(into.toString()).sink().buffer().use { it.writeAll(source) }
            }
        }

    override suspend fun info(name: String): Outcome<DriveFile?> =
        try {
            val file = withContext(Dispatchers.IO) { find(token(), name) }
            Outcome.Success(file?.let { DriveFile(it.size, it.modified) })
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Outcome.Failure(AppError.Storage(e.message ?: "Google Drive did not answer."))
        }

    // ---- Drive

    private class Found(
        val id: String,
        val size: Long,
        val modified: Long?,
    )

    private class NotThere : IOException("There is no backup in Google Drive yet.")

    private fun find(
        token: String,
        name: String,
    ): Found? {
        val url =
            "https://www.googleapis.com/drive/v3/files"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("spaces", "appDataFolder")
                .addQueryParameter("q", "name = '$name' and trashed = false")
                .addQueryParameter("fields", "files(id,size,modifiedTime)")
                .addQueryParameter("orderBy", "modifiedTime desc")
                .addQueryParameter("pageSize", "1")
                .build()
        http
            .newCall(
                Request
                    .Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .build(),
            ).execute()
            .use { response ->
                check(response.code)
                val files = JSONObject(response.body!!.string()).optJSONArray("files") ?: return null
                if (files.length() == 0) return null
                val first = files.getJSONObject(0)
                return Found(
                    id = first.getString("id"),
                    size = first.optString("size", "0").toLongOrNull() ?: 0L,
                    modified =
                        first
                            .optString(
                                "modifiedTime",
                            ).takeIf { it.isNotEmpty() }
                            ?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() },
                )
            }
    }

    private fun create(
        token: String,
        name: String,
    ): String {
        val json = JSONObject().put("name", name).put("parents", org.json.JSONArray().put("appDataFolder")).toString()
        val req =
            Request
                .Builder()
                .url("https://www.googleapis.com/drive/v3/files?fields=id")
                .header("Authorization", "Bearer $token")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
        http.newCall(req).execute().use { response ->
            check(response.code)
            return JSONObject(response.body!!.string()).getString("id")
        }
    }

    private fun check(code: Int) {
        if (code in 200..299) return
        throw IOException(
            when (code) {
                401, 403 -> "Google Drive refused access. Sign in again."
                404 -> "That file is not in Google Drive."
                else -> "Google Drive answered with an error ($code)."
            },
        )
    }

    private suspend fun call(block: suspend () -> Unit): Outcome<Unit> =
        try {
            withContext(Dispatchers.IO) { block() }
            Outcome.Success(Unit)
        } catch (e: NotThere) {
            Outcome.Failure(AppError.NotFound(e.message ?: "There is no backup in Google Drive yet."))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Outcome.Failure(AppError.Storage(e.message ?: "Google Drive did not answer."))
        }

    // ---- Sign in

    private suspend fun token(): String {
        val result = authorize()
        if (result.hasResolution()) throw IOException("Your Google sign in expired. Sign in again.")
        return result.accessToken ?: throw IOException("Sign in to Google first.")
    }

    private suspend fun authorize(): AuthorizationResult =
        suspendCancellableCoroutine { continuation ->
            Identity
                .getAuthorizationClient(context)
                .authorize(request)
                .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
                .addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
        }

    private fun emailOf(token: String): String? =
        try {
            val req =
                Request
                    .Builder()
                    .url(
                        "https://www.googleapis.com/oauth2/v3/userinfo",
                    ).header("Authorization", "Bearer $token")
                    .build()
            http.newCall(req).execute().use { response ->
                if (!response.isSuccessful) null else JSONObject(response.body!!.string()).optString("email").takeIf { it.isNotEmpty() }
            }
        } catch (e: IOException) {
            null
        }

    private companion object {
        const val DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
        const val SIGNED_IN = "signed_in"
        const val EMAIL = "email"
        val OCTET = "application/octet-stream".toMediaType()
    }
}
