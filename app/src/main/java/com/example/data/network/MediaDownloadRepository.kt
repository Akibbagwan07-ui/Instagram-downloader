package com.example.data.network

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

sealed interface ProbeResult {
    data class Valid(val item: MediaItem) : ProbeResult
    data class Invalid(val url: String, val reason: String, val isInstagramWebpage: Boolean = false) : ProbeResult
}

data class SavedMediaResult(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val bytesWritten: Long
)

data class ZipBatchResult(
    val uri: Uri?,
    val displayName: String,
    val succeededCount: Int,
    val failedItems: List<Pair<String, String>>,
    val totalBytesWritten: Long
)

class MediaDownloadRepository(
    private val context: Context,
    private val client: OkHttpClient
) {

    suspend fun probeDirectUrl(rawUrl: String): ProbeResult = withContext(Dispatchers.IO) {
        when (val classified = UrlValidator.classifyDirectUrl(rawUrl)) {
            is ParsedDirectUrl.InstagramWebpage -> {
                ProbeResult.Invalid(
                    url = classified.url,
                    reason = "Instagram ${classified.kind} webpage links require official Graph API authorization or a direct video file URL. ReelGrab never bypasses login or access controls.",
                    isInstagramWebpage = true
                )
            }

            is ParsedDirectUrl.InsecureHttp -> {
                ProbeResult.Invalid(
                    url = classified.url,
                    reason = "Only HTTPS URLs are allowed for security. Try replacing http:// with https:// if the host supports it."
                )
            }

            is ParsedDirectUrl.Invalid -> {
                ProbeResult.Invalid(url = classified.url, reason = classified.reason)
            }

            is ParsedDirectUrl.ValidHttps -> {
                probeHttpsEndpoint(classified.normalizedUrl, classified.host)
            }
        }
    }

    private suspend fun probeHttpsEndpoint(url: String, host: String): ProbeResult {
        val headRequest = Request.Builder()
            .url(url)
            .head()
            .header("Accept", "video/*,application/octet-stream,*/*;q=0.1")
            .build()

        var statusCode = -1
        var contentType = ""
        var contentLength = -1L
        var contentDisposition: String? = null
        var resolvedUrl = url

        try {
            client.newCall(headRequest).execute().use { resp ->
                statusCode = resp.code
                contentType = resp.header("Content-Type").orEmpty()
                contentLength = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                contentDisposition = resp.header("Content-Disposition")
                resolvedUrl = resp.request.url.toString()
            }
        } catch (_: IOException) {
            // Fall through to ranged GET probe in case host blocks HEAD requests.
        }

        // Some CDNs return 403/405/400 on HEAD or fail HEAD outright. Probe with 1-byte Range GET.
        if (statusCode !in 200..299 && statusCode != 206) {
            val rangeRequest = Request.Builder()
                .url(url)
                .get()
                .header("Range", "bytes=0-0")
                .header("Accept", "video/*,application/octet-stream,*/*;q=0.1")
                .build()

            try {
                client.newCall(rangeRequest).execute().use { resp ->
                    statusCode = resp.code
                    contentType = resp.header("Content-Type").orEmpty()
                    contentDisposition = resp.header("Content-Disposition")
                    resolvedUrl = resp.request.url.toString()
                    val contentRangeTotal = resp.header("Content-Range")
                        ?.substringAfterLast('/')
                        ?.toLongOrNull()
                    contentLength = contentRangeTotal
                        ?: resp.header("Content-Length")?.toLongOrNull()
                        ?: -1L
                }
            } catch (e: IOException) {
                return ProbeResult.Invalid(
                    url = url,
                    reason = "Could not connect to $host: ${e.localizedMessage ?: "Network error"}"
                )
            }
        }

        if (statusCode !in 200..299 && statusCode != 206) {
            val message = when (statusCode) {
                401, 403 -> "Access denied (HTTP $statusCode). This URL may require authentication or expired."
                404 -> "File not found (HTTP 404)."
                429 -> "Rate limited by host (HTTP 429). Try again later."
                else -> "Server returned HTTP $statusCode."
            }
            return ProbeResult.Invalid(url = url, reason = message)
        }

        val normalizedMime = contentType.substringBefore(';').trim().lowercase(Locale.ROOT)
        if (normalizedMime.startsWith("text/html") || normalizedMime.startsWith("application/xhtml")) {
            return ProbeResult.Invalid(
                url = url,
                reason = "This URL points to a webpage (text/html), not a direct video file. Paste a direct .mp4 / .webm / .mov file link instead."
            )
        }

        if (normalizedMime.startsWith("application/json") || normalizedMime.startsWith("text/plain")) {
            return ProbeResult.Invalid(
                url = url,
                reason = "Server returned $normalizedMime instead of a video stream."
            )
        }

        val urlLower = resolvedUrl.lowercase(Locale.ROOT)
        val hasVideoExtension = urlLower.substringBefore('?').let {
            it.endsWith(".mp4") || it.endsWith(".mov") || it.endsWith(".webm") || it.endsWith(".m4v") || it.endsWith(".3gp")
        }
        val isSupportedMedia = normalizedMime.startsWith("video/") ||
            normalizedMime == "application/octet-stream" ||
            normalizedMime.isEmpty() ||
            hasVideoExtension

        if (!isSupportedMedia) {
            return ProbeResult.Invalid(
                url = url,
                reason = "Unsupported content type ($normalizedMime). Only direct video files are supported."
            )
        }

        val finalMime = if (normalizedMime.startsWith("video/")) normalizedMime else "video/mp4"
        val suggestedName = extractFilenameFromDisposition(contentDisposition)
            ?: resolvedUrl.substringBefore('?').substringAfterLast('/').ifEmpty { "video" }
        val ext = UrlValidator.extensionForMimeType(finalMime)
        val filename = UrlValidator.sanitizeFilename(suggestedName, ext)
        val title = filename.substringBeforeLast('.').replace('_', ' ').ifBlank { host }

        val id = "url_${sha256Short(url)}"
        val (thumbPath, durationMs) = extractRemoteThumbnail(id, resolvedUrl)

        return ProbeResult.Valid(
            MediaItem(
                id = id,
                title = title,
                mediaUrl = resolvedUrl,
                filename = filename,
                sourceHost = host.removePrefix("www."),
                sourceType = MediaSourceType.DIRECT_URL,
                mimeType = finalMime,
                contentLengthBytes = contentLength,
                durationMs = durationMs,
                thumbnailUrl = null,
                localThumbnailPath = thumbPath,
                isSelected = true
            )
        )
    }

    private suspend fun extractRemoteThumbnail(itemId: String, videoUrl: String): Pair<String?, Long?> {
        currentCoroutineContext().ensureActive()
        val thumbDir = File(context.cacheDir, "thumbs").apply { mkdirs() }
        val thumbFile = File(thumbDir, "$itemId.jpg")
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoUrl, emptyMap())
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
            val bitmap = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (bitmap != null) {
                FileOutputStream(thumbFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 78, fos)
                }
                bitmap.recycle()
                thumbFile.absolutePath to durationMs
            } else {
                null to durationMs
            }
        } catch (_: Throwable) {
            null to null
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun downloadSingleItem(
        item: MediaItem,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit
    ): Result<SavedMediaResult> = withContext(Dispatchers.IO) {
        val target = createDownloadTarget(item.filename, item.mimeType)
            ?: return@withContext Result.failure(IOException("Could not create file in Downloads/ReelGrab."))

        try {
            var totalBytes = item.contentLengthBytes
            var written = 0L

            val request = Request.Builder()
                .url(item.mediaUrl)
                .get()
                .header("Accept", "video/*,application/octet-stream,*/*;q=0.1")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Server returned HTTP ${response.code}.")
                }
                val contentType = response.header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
                    .orEmpty()
                if (contentType.startsWith("text/html")) {
                    throw IOException("Server returned an HTML page instead of video data.")
                }

                val body = response.body ?: throw IOException("Empty response body from server.")
                if (body.contentLength() > 0L) {
                    totalBytes = body.contentLength()
                }

                target.openOutputStream().use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(32 * 1024)
                        var lastEmitTime = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            written += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 80L) {
                                lastEmitTime = now
                                onProgress(written, totalBytes)
                            }
                        }
                    }
                }
            }

            if (written <= 0L) {
                throw IOException("Downloaded file was empty (0 bytes).")
            }

            onProgress(written, if (totalBytes > 0L) totalBytes else written)
            target.finalizeTarget()

            Result.success(
                SavedMediaResult(
                    uri = target.uri,
                    displayName = target.displayName,
                    mimeType = item.mimeType,
                    bytesWritten = written
                )
            )
        } catch (ce: CancellationException) {
            target.abortAndDelete()
            throw ce
        } catch (e: Throwable) {
            target.abortAndDelete()
            Result.failure(e)
        }
    }

    suspend fun downloadAsZip(
        items: List<MediaItem>,
        onItemStatus: (itemId: String, status: com.example.data.model.ItemDownloadStatus) -> Unit = { _, _ -> },
        onProgress: (
            currentIndex: Int,
            totalCount: Int,
            currentTitle: String,
            currentBytes: Long,
            currentTotalBytes: Long,
            overallProgress: Float
        ) -> Unit
    ): Result<ZipBatchResult> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No videos selected."))
        }

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val zipFilename = "ReelGrab_$timestamp.zip"
        val target = createDownloadTarget(zipFilename, "application/zip")
            ?: return@withContext Result.failure(IOException("Could not create ZIP file in Downloads/ReelGrab."))

        val usedEntryNames = mutableSetOf<String>()
        val failedItems = mutableListOf<Pair<String, String>>()
        val succeededItemMeta = mutableListOf<Triple<String, String, Long>>()
        var succeededCount = 0
        var totalBytesWritten = 0L

        try {
            target.openOutputStream().use { rawOut ->
                ZipOutputStream(rawOut).apply {
                    // Use NO_COMPRESSION so already-compressed MP4/WebM videos stream rapidly on mobile.
                    setMethod(ZipOutputStream.DEFLATED)
                    setLevel(Deflater.NO_COMPRESSION)
                }.use { zipOut ->
                    items.forEachIndexed { index, item ->
                        currentCoroutineContext().ensureActive()
                        val entryBase = uniqueEntryName(item.filename, usedEntryNames)
                        val expectedSize = item.contentLengthBytes.coerceAtLeast(-1L)

                        onItemStatus(item.id, com.example.data.model.ItemDownloadStatus.Downloading(0L, expectedSize))
                        onProgress(
                            index + 1,
                            items.size,
                            item.title,
                            0L,
                            expectedSize,
                            index.toFloat() / items.size.toFloat()
                        )

                        try {
                            val request = Request.Builder()
                                .url(item.mediaUrl)
                                .get()
                                .header("Accept", "video/*,application/octet-stream,*/*;q=0.1")
                                .build()

                            client.newCall(request).execute().use { response ->
                                if (!response.isSuccessful) {
                                    throw IOException("HTTP ${response.code}")
                                }
                                val contentType = response.header("Content-Type")
                                    ?.substringBefore(';')
                                    ?.trim()
                                    ?.lowercase(Locale.ROOT)
                                    .orEmpty()
                                if (contentType.startsWith("text/html")) {
                                    throw IOException("Server returned HTML webpage instead of video")
                                }
                                val body = response.body ?: throw IOException("Empty response body")
                                val itemTotal = if (body.contentLength() > 0L) body.contentLength() else expectedSize

                                zipOut.putNextEntry(ZipEntry(entryBase))
                                var itemWritten = 0L
                                val buffer = ByteArray(32 * 1024)
                                var lastEmitTime = 0L

                                body.byteStream().use { input ->
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        zipOut.write(buffer, 0, read)
                                        itemWritten += read
                                        totalBytesWritten += read
                                        val now = System.currentTimeMillis()
                                        if (now - lastEmitTime >= 90L) {
                                            lastEmitTime = now
                                            val itemFraction = if (itemTotal > 0L) {
                                                (itemWritten.toFloat() / itemTotal).coerceIn(0f, 1f)
                                            } else 0.5f
                                            val overall = ((index + itemFraction) / items.size.toFloat()).coerceIn(0f, 1f)
                                            onItemStatus(
                                                item.id,
                                                com.example.data.model.ItemDownloadStatus.Downloading(itemWritten, itemTotal)
                                            )
                                            onProgress(index + 1, items.size, item.title, itemWritten, itemTotal, overall)
                                        }
                                    }
                                }
                                zipOut.closeEntry()

                                if (itemWritten <= 0L) {
                                    throw IOException("0 bytes received")
                                }
                                succeededCount++
                                succeededItemMeta.add(Triple(item.id, entryBase, itemWritten))
                            }
                        } catch (ce: CancellationException) {
                            onItemStatus(item.id, com.example.data.model.ItemDownloadStatus.Idle)
                            throw ce
                        } catch (e: Throwable) {
                            runCatching { zipOut.closeEntry() }
                            val reason = e.localizedMessage ?: "Download failed"
                            failedItems.add(item.title to reason)
                            onItemStatus(item.id, com.example.data.model.ItemDownloadStatus.Failed(reason))
                        }
                    }

                    // Write transparent failure summary inside the ZIP if some items failed.
                    if (succeededCount > 0 && failedItems.isNotEmpty()) {
                        val report = buildString {
                            appendLine("ReelGrab ZIP Report")
                            appendLine("Succeeded: $succeededCount")
                            appendLine("Failed: ${failedItems.size}")
                            appendLine()
                            failedItems.forEach { (title, reason) ->
                                appendLine("- $title: $reason")
                            }
                        }.toByteArray(Charsets.UTF_8)
                        zipOut.putNextEntry(ZipEntry("FAILED_DOWNLOADS.txt"))
                        zipOut.write(report)
                        zipOut.closeEntry()
                    }
                }
            }

            if (succeededCount == 0) {
                target.abortAndDelete()
                val summary = failedItems.firstOrNull()?.second ?: "All selected downloads failed."
                return@withContext Result.failure(IOException("Could not create ZIP: $summary"))
            }

            target.finalizeTarget()
            succeededItemMeta.forEach { (id, _, written) ->
                onItemStatus(
                    id,
                    com.example.data.model.ItemDownloadStatus.Completed(
                        savedUri = target.uri,
                        savedDisplayName = target.displayName,
                        mimeType = "application/zip",
                        bytesWritten = written,
                        packagedInZip = true
                    )
                )
            }
            Result.success(
                ZipBatchResult(
                    uri = target.uri,
                    displayName = target.displayName,
                    succeededCount = succeededCount,
                    failedItems = failedItems,
                    totalBytesWritten = totalBytesWritten
                )
            )
        } catch (ce: CancellationException) {
            target.abortAndDelete()
            throw ce
        } catch (e: Throwable) {
            target.abortAndDelete()
            Result.failure(e)
        }
    }

    private fun uniqueEntryName(rawName: String, used: MutableSet<String>): String {
        val clean = UrlValidator.sanitizeFilename(rawName, "mp4")
        if (used.add(clean)) return clean
        val dotIndex = clean.lastIndexOf('.')
        val stem = if (dotIndex > 0) clean.substring(0, dotIndex) else clean
        val ext = if (dotIndex > 0) clean.substring(dotIndex) else ""
        var counter = 2
        while (true) {
            val candidate = "${stem}_$counter$ext"
            if (used.add(candidate)) return candidate
            counter++
        }
    }

    private fun extractFilenameFromDisposition(disposition: String?): String? {
        if (disposition.isNullOrBlank()) return null
        val utf8Match = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(disposition)
        if (utf8Match != null) {
            return runCatching { java.net.URLDecoder.decode(utf8Match.groupValues[1], "UTF-8") }
                .getOrNull()?.trim('"', ' ')
        }
        val match = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(disposition)
        return match?.groupValues?.getOrNull(1)?.trim('"', ' ')
    }

    private fun sha256Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.take(6).joinToString("") { "%02x".format(it) }
    }

    private interface DownloadTarget {
        val uri: Uri
        val displayName: String
        fun openOutputStream(): OutputStream
        fun finalizeTarget()
        fun abortAndDelete()
    }

    private fun createDownloadTarget(filename: String, mimeType: String): DownloadTarget? {
        val resolver = context.contentResolver
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ReelGrab")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            object : DownloadTarget {
                override val uri: Uri = uri
                override val displayName: String = filename
                override fun openOutputStream(): OutputStream {
                    return resolver.openOutputStream(uri)
                        ?: throw IOException("Unable to open output stream for $filename")
                }

                override fun finalizeTarget() {
                    val doneValues = ContentValues().apply {
                        put(MediaStore.Downloads.IS_PENDING, 0)
                    }
                    resolver.update(uri, doneValues, null, null)
                }

                override fun abortAndDelete() {
                    runCatching { resolver.delete(uri, null, null) }
                }
            }
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "ReelGrab"
            ).apply { mkdirs() }
            var outFile = File(downloadsDir, filename)
            var counter = 2
            while (outFile.exists()) {
                val stem = filename.substringBeforeLast('.')
                val ext = filename.substringAfterLast('.', "")
                outFile = File(downloadsDir, if (ext.isNotEmpty()) "${stem}_$counter.$ext" else "${stem}_$counter")
                counter++
            }
            object : DownloadTarget {
                override val uri: Uri = Uri.fromFile(outFile)
                override val displayName: String = outFile.name
                override fun openOutputStream(): OutputStream = FileOutputStream(outFile)
                override fun finalizeTarget() {
                    MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf(mimeType), null)
                }

                override fun abortAndDelete() {
                    runCatching { outFile.delete() }
                }
            }
        }
    }
}
