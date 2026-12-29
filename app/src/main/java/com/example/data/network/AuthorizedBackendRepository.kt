package com.example.data.network

import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.model.UrlProbeError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URI

data class BackendStatusInfo(
    val baseUrl: String,
    val authorizedUsername: String?,
    val accountType: String?,
    val isMetaAuthorized: Boolean
)

data class BackendResolveResult(
    val items: List<MediaItem>,
    val errors: List<UrlProbeError>
)

/**
 * Client for a user-operated, secure HTTPS backend that performs official Meta/Instagram
 * Graph API calls server-side so App Secrets and OAuth tokens are never stored in the APK.
 *
 * Expected JSON contract:
 *  - GET  {baseUrl}/api/status
 *      -> { "authorized": true, "username": "handle", "accountType": "CREATOR" }
 *  - POST {baseUrl}/api/profile-reels   { "profileUrl": "...", "username": "..." }
 *      -> { "items": [ { id, title, mediaUrl, thumbnailUrl, mimeType, contentLengthBytes, durationMs, timestamp, permalink } ] }
 *  - POST {baseUrl}/api/resolve-urls    { "urls": ["https://..."] }
 *      -> { "items": [ ... ], "errors": [ { "url": "...", "reason": "..." } ] }
 */
class AuthorizedBackendRepository(
    private val client: OkHttpClient
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun verifyBackend(
        rawBaseUrl: String,
        sessionToken: String?
    ): GraphResult<BackendStatusInfo> = withContext(Dispatchers.IO) {
        val validated = UrlValidator.validateBackendBaseUrl(rawBaseUrl)
        if (validated is ValidatedBackendUrl.Invalid) {
            return@withContext GraphResult.Failure(validated.reason)
        }
        val baseUrl = (validated as ValidatedBackendUrl.Valid).baseUrl

        val request = Request.Builder()
            .url("$baseUrl/api/status")
            .header("Accept", "application/json")
            .apply {
                if (!sessionToken.isNullOrBlank()) {
                    header("Authorization", "Bearer ${sessionToken.trim()}")
                }
            }
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext GraphResult.Failure(parseErrorMessage(body, response.code))
                }
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@withContext GraphResult.Failure("Backend returned non-JSON data from /api/status.")

                GraphResult.Success(
                    BackendStatusInfo(
                        baseUrl = baseUrl,
                        authorizedUsername = json.optString("username").trim().ifEmpty { null },
                        accountType = json.optString("accountType").trim().ifEmpty { null },
                        isMetaAuthorized = json.optBoolean("authorized", false)
                    )
                )
            }
        } catch (e: IOException) {
            GraphResult.Failure("Could not reach backend: ${e.localizedMessage ?: "Check HTTPS URL and network."}")
        }
    }

    suspend fun fetchProfileReels(
        baseUrl: String,
        sessionToken: String?,
        profileUrl: String,
        username: String
    ): GraphResult<List<MediaItem>> = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("profileUrl", profileUrl)
            .put("username", username)
            .toString()

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/profile-reels")
            .header("Accept", "application/json")
            .apply {
                if (!sessionToken.isNullOrBlank()) {
                    header("Authorization", "Bearer ${sessionToken.trim()}")
                }
            }
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext GraphResult.Failure(parseErrorMessage(body, response.code))
                }
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@withContext GraphResult.Failure("Backend returned invalid JSON from /api/profile-reels.")

                val items = parseMediaItems(json.optJSONArray("items"))
                GraphResult.Success(items)
            }
        } catch (e: IOException) {
            GraphResult.Failure("Backend request failed: ${e.localizedMessage ?: "Network error."}")
        }
    }

    suspend fun resolveReelUrls(
        baseUrl: String,
        sessionToken: String?,
        urls: List<String>
    ): GraphResult<BackendResolveResult> = withContext(Dispatchers.IO) {
        val urlsArray = JSONArray()
        urls.forEach { urlsArray.put(it) }
        val payload = JSONObject().put("urls", urlsArray).toString()

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/api/resolve-urls")
            .header("Accept", "application/json")
            .apply {
                if (!sessionToken.isNullOrBlank()) {
                    header("Authorization", "Bearer ${sessionToken.trim()}")
                }
            }
            .post(payload.toRequestBody(jsonMediaType))
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext GraphResult.Failure(parseErrorMessage(body, response.code))
                }
                val json = runCatching { JSONObject(body) }.getOrNull()
                    ?: return@withContext GraphResult.Failure("Backend returned invalid JSON from /api/resolve-urls.")

                val items = parseMediaItems(json.optJSONArray("items"))
                val errors = mutableListOf<UrlProbeError>()
                val errorsArray = json.optJSONArray("errors")
                if (errorsArray != null) {
                    for (i in 0 until errorsArray.length()) {
                        val obj = errorsArray.optJSONObject(i) ?: continue
                        val url = obj.optString("url").trim()
                        val reason = obj.optString("reason").trim().ifEmpty { "Unauthorized or unavailable." }
                        if (url.isNotEmpty()) {
                            errors.add(
                                UrlProbeError(
                                    url = url,
                                    reason = reason,
                                    isInstagramWebpage = UrlValidator.isInstagramUrl(url)
                                )
                            )
                        }
                    }
                }
                GraphResult.Success(BackendResolveResult(items = items, errors = errors))
            }
        } catch (e: IOException) {
            GraphResult.Failure("Backend URL resolution failed: ${e.localizedMessage ?: "Network error."}")
        }
    }

    private fun parseMediaItems(array: JSONArray?): List<MediaItem> {
        if (array == null) return emptyList()
        val result = mutableListOf<MediaItem>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val mediaUrl = obj.optString("mediaUrl").trim()
            if (!mediaUrl.startsWith("https://", ignoreCase = true)) continue
            val id = obj.optString("id").trim().ifEmpty { "backend_$i" }
            val title = obj.optString("title").trim()
                .ifEmpty { obj.optString("caption").trim().lineSequence().firstOrNull().orEmpty() }
                .ifEmpty { "Authorized Reel $id" }
                .take(80)
            val mimeType = obj.optString("mimeType").trim().ifEmpty { "video/mp4" }
            val ext = UrlValidator.extensionForMimeType(mimeType)
            val filename = UrlValidator.sanitizeFilename(
                obj.optString("filename").trim().ifEmpty { "reel_$id.$ext" },
                ext
            )
            val thumb = obj.optString("thumbnailUrl").trim()
                .takeIf { it.startsWith("https://", ignoreCase = true) }
            val permalink = obj.optString("permalink").trim()
                .takeIf { it.startsWith("https://", ignoreCase = true) }
            val length = obj.optLong("contentLengthBytes", -1L)
            val duration = obj.optLong("durationMs", -1L).takeIf { it > 0L }
            val timestamp = obj.optString("timestamp").trim().take(10).ifEmpty { null }
            val host = runCatching { URI(mediaUrl).host.orEmpty() }
                .getOrDefault("authorized CDN")
                .removePrefix("www.")

            result.add(
                MediaItem(
                    id = "bk_$id",
                    title = title,
                    mediaUrl = mediaUrl,
                    filename = filename,
                    sourceHost = host,
                    sourceType = MediaSourceType.BACKEND_REEL,
                    mimeType = mimeType,
                    contentLengthBytes = length,
                    durationMs = duration,
                    timestampLabel = timestamp,
                    thumbnailUrl = thumb,
                    permalink = permalink,
                    isSelected = true
                )
            )
        }
        return result
    }

    private fun parseErrorMessage(body: String, code: Int): String {
        val jsonMsg = runCatching {
            val obj = JSONObject(body)
            obj.optString("error").ifEmpty { obj.optString("message") }
        }.getOrNull()?.trim()

        return when {
            !jsonMsg.isNullOrEmpty() -> "Backend ($code): $jsonMsg"
            code == 401 -> "Unauthorized (401): Check your backend session token."
            code == 403 -> "Forbidden (403): Backend refused access to this resource."
            code == 404 -> "Endpoint not found (404). Verify your backend implements /api/status, /api/profile-reels, and /api/resolve-urls."
            else -> "Backend returned HTTP $code."
        }
    }
}
