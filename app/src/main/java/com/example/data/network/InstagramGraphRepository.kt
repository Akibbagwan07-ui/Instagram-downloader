package com.example.data.network

import com.example.data.model.GraphHost
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.Locale

data class GraphProfileInfo(
    val userId: String,
    val username: String,
    val accountType: String?
)

sealed interface GraphResult<out T> {
    data class Success<T>(val data: T) : GraphResult<T>
    data class Failure(val message: String) : GraphResult<Nothing>
}

class InstagramGraphRepository(
    private val client: OkHttpClient
) {

    suspend fun verifyToken(
        host: GraphHost,
        accessToken: String,
        igUserId: String = ""
    ): GraphResult<GraphProfileInfo> = withContext(Dispatchers.IO) {
        val cleanToken = accessToken.trim()
        if (cleanToken.isEmpty()) {
            return@withContext GraphResult.Failure("Paste a valid Meta Graph API access token.")
        }

        val targetId = igUserId.trim().ifEmpty { "me" }
        val fields = if (host == GraphHost.INSTAGRAM) {
            "id,username,account_type"
        } else {
            "id,username"
        }

        val httpUrl = "${host.baseUrl}/$targetId".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("fields", fields)
            ?.addQueryParameter("access_token", cleanToken)
            ?.build()
            ?: return@withContext GraphResult.Failure("Invalid Graph API endpoint configuration.")

        val request = Request.Builder()
            .url(httpUrl)
            .header("Accept", "application/json")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext GraphResult.Failure(parseGraphError(bodyString, response.code))
                }
                val json = runCatching { JSONObject(bodyString) }.getOrNull()
                    ?: return@withContext GraphResult.Failure("Unexpected non-JSON response from Meta Graph API.")

                val id = json.optString("id").trim()
                val username = json.optString("username").trim()
                val accountType = json.optString("account_type").trim().ifEmpty { null }

                if (id.isEmpty()) {
                    return@withContext GraphResult.Failure("Token verified without an Instagram user ID. If using graph.facebook.com, provide your Instagram Business/Creator User ID.")
                }

                GraphResult.Success(
                    GraphProfileInfo(
                        userId = id,
                        username = username.ifEmpty { id },
                        accountType = accountType
                    )
                )
            }
        } catch (e: IOException) {
            GraphResult.Failure("Network error reaching ${host.label}: ${e.localizedMessage ?: "Check connection."}")
        }
    }

    suspend fun fetchAuthorizedReels(
        host: GraphHost,
        userId: String,
        accessToken: String,
        maxPages: Int = 4
    ): GraphResult<List<MediaItem>> = withContext(Dispatchers.IO) {
        val cleanToken = accessToken.trim()
        val items = mutableListOf<MediaItem>()

        var nextUrl: String? = "${host.baseUrl}/$userId/media".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter(
                "fields",
                "id,caption,media_type,media_product_type,media_url,thumbnail_url,permalink,timestamp"
            )
            ?.addQueryParameter("limit", "50")
            ?.addQueryParameter("access_token", cleanToken)
            ?.build()
            ?.toString()

        var pagesFetched = 0
        while (nextUrl != null && pagesFetched < maxPages) {
            val currentUrl = nextUrl
            // Ensure pagination stays strictly on official Meta Graph API HTTPS hosts.
            val parsedHost = runCatching { URI(currentUrl).host?.lowercase(Locale.ROOT) }.getOrNull()
            if (parsedHost != "graph.instagram.com" && parsedHost != "graph.facebook.com") {
                return@withContext GraphResult.Failure("Refused unexpected pagination host from API response.")
            }

            val request = Request.Builder()
                .url(currentUrl)
                .header("Accept", "application/json")
                .get()
                .build()

            try {
                client.newCall(request).execute().use { response ->
                    val bodyString = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext GraphResult.Failure(parseGraphError(bodyString, response.code))
                    }

                    val json = runCatching { JSONObject(bodyString) }.getOrNull()
                        ?: return@withContext GraphResult.Failure("Invalid JSON response from Meta Graph API.")

                    val dataArray = json.optJSONArray("data")
                    if (dataArray != null) {
                        for (i in 0 until dataArray.length()) {
                            val obj = dataArray.optJSONObject(i) ?: continue
                            val mediaType = obj.optString("media_type").uppercase(Locale.ROOT)
                            val productType = obj.optString("media_product_type").uppercase(Locale.ROOT)
                            val mediaUrl = obj.optString("media_url").trim()

                            // Only keep actual downloadable video/reel items that include an authorized media_url.
                            val isVideoOrReel = mediaType == "VIDEO" || productType == "REELS"
                            if (!isVideoOrReel || mediaUrl.isEmpty() || !mediaUrl.startsWith("https://")) {
                                continue
                            }

                            val id = obj.optString("id").ifEmpty { "reel_$i" }
                            val rawCaption = obj.optString("caption").trim()
                            val title = rawCaption
                                .lineSequence()
                                .firstOrNull { it.isNotBlank() }
                                ?.take(72)
                                ?: if (productType == "REELS") "Reel $id" else "Video $id"

                            val thumbnailUrl = obj.optString("thumbnail_url").trim().ifEmpty { null }
                            val permalink = obj.optString("permalink").trim().ifEmpty { null }
                            val timestamp = obj.optString("timestamp").trim()
                                .take(10)
                                .ifEmpty { null }
                            val hostName = runCatching { URI(mediaUrl).host.orEmpty() }
                                .getOrDefault("instagram CDN")
                                .removePrefix("www.")

                            items.add(
                                MediaItem(
                                    id = "ig_$id",
                                    title = title,
                                    mediaUrl = mediaUrl,
                                    filename = UrlValidator.sanitizeFilename("reel_$id.mp4", "mp4"),
                                    sourceHost = hostName,
                                    sourceType = if (productType == "REELS") {
                                        MediaSourceType.GRAPH_API_REEL
                                    } else {
                                        MediaSourceType.GRAPH_API_VIDEO
                                    },
                                    mimeType = "video/mp4",
                                    timestampLabel = timestamp,
                                    thumbnailUrl = thumbnailUrl,
                                    permalink = permalink,
                                    isSelected = true
                                )
                            )
                        }
                    }

                    nextUrl = json.optJSONObject("paging")
                        ?.optString("next")
                        ?.trim()
                        ?.ifEmpty { null }
                }
            } catch (e: IOException) {
                return@withContext GraphResult.Failure(
                    "Network error while fetching authorized media: ${e.localizedMessage ?: "Check connection."}"
                )
            }
            pagesFetched++
        }

        GraphResult.Success(items)
    }

    private fun parseGraphError(body: String, httpCode: Int): String {
        val jsonError = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull()?.trim()

        return when {
            !jsonError.isNullOrEmpty() -> "Meta Graph API ($httpCode): $jsonError"
            httpCode == 401 -> "Unauthorized (401): Your access token is invalid or expired."
            httpCode == 403 -> "Forbidden (403): Token lacks permission to read this account's media."
            else -> "Meta Graph API returned HTTP $httpCode."
        }
    }
}
