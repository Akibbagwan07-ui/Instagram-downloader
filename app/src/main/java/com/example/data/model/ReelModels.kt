package com.example.data.model

import android.net.Uri

enum class InputMode {
    PROFILE,
    DIRECT_URLS
}

enum class AuthMode {
    SECURE_BACKEND,
    DIRECT_GRAPH_API
}

enum class GraphHost(val baseUrl: String, val label: String) {
    INSTAGRAM("https://graph.instagram.com", "graph.instagram.com"),
    FACEBOOK("https://graph.facebook.com/v21.0", "graph.facebook.com")
}

enum class MediaSourceType {
    BACKEND_REEL,
    GRAPH_API_REEL,
    GRAPH_API_VIDEO,
    DIRECT_URL
}

sealed interface ItemDownloadStatus {
    data object Idle : ItemDownloadStatus
    data class Downloading(
        val bytesDownloaded: Long,
        val totalBytes: Long
    ) : ItemDownloadStatus {
        val progress: Float?
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else null
    }
    data class Completed(
        val savedUri: Uri,
        val savedDisplayName: String,
        val mimeType: String,
        val bytesWritten: Long,
        val packagedInZip: Boolean = false
    ) : ItemDownloadStatus
    data class Failed(val message: String) : ItemDownloadStatus
}

data class MediaItem(
    val id: String,
    val title: String,
    val mediaUrl: String,
    val filename: String,
    val sourceHost: String,
    val sourceType: MediaSourceType,
    val mimeType: String = "video/mp4",
    val contentLengthBytes: Long = -1L,
    val durationMs: Long? = null,
    val timestampLabel: String? = null,
    val thumbnailUrl: String? = null,
    val localThumbnailPath: String? = null,
    val permalink: String? = null,
    val isSelected: Boolean = true,
    val downloadStatus: ItemDownloadStatus = ItemDownloadStatus.Idle
)

sealed interface ApiConnectionState {
    data object Disconnected : ApiConnectionState
    data object Verifying : ApiConnectionState
    data class Connected(
        val username: String,
        val userId: String,
        val accountType: String?,
        val host: GraphHost,
        val accessToken: String
    ) : ApiConnectionState
    data class Error(val message: String) : ApiConnectionState
}

sealed interface BackendConnectionState {
    data object Disconnected : BackendConnectionState
    data object Verifying : BackendConnectionState
    data class Connected(
        val baseUrl: String,
        val authorizedUsername: String?,
        val accountType: String?,
        val isMetaAuthorized: Boolean,
        val sessionToken: String?
    ) : BackendConnectionState
    data class Error(val message: String) : BackendConnectionState
}

data class ApiLimitationNotice(
    val title: String,
    val detail: String,
    val requestedProfileUrl: String? = null,
    val requestedUsername: String? = null,
    val showConnectApiAction: Boolean = true,
    val showSwitchToDirectAction: Boolean = true
)

sealed interface BatchDownloadState {
    data object Idle : BatchDownloadState
    data class Running(
        val isZip: Boolean,
        val currentIndex: Int,
        val totalCount: Int,
        val currentTitle: String,
        val currentBytes: Long,
        val currentTotalBytes: Long,
        val overallProgress: Float
    ) : BatchDownloadState
    data class Completed(
        val isZip: Boolean,
        val savedUri: Uri,
        val displayName: String,
        val mimeType: String,
        val succeededCount: Int,
        val failedItems: List<Pair<String, String>>,
        val totalBytesWritten: Long
    ) : BatchDownloadState
    data class Failed(val message: String) : BatchDownloadState
    data object Cancelled : BatchDownloadState
}

data class UrlProbeError(
    val url: String,
    val reason: String,
    val isInstagramWebpage: Boolean = false
)

data class ReelGrabUiState(
    val inputMode: InputMode = InputMode.PROFILE,
    val profileUrlInput: String = "",
    val directUrlsInput: String = "",
    val isFetching: Boolean = false,
    val inputError: String? = null,
    val limitationNotice: ApiLimitationNotice? = null,
    val probeErrors: List<UrlProbeError> = emptyList(),
    val items: List<MediaItem> = emptyList(),
    val apiConnection: ApiConnectionState = ApiConnectionState.Disconnected,
    val backendConnection: BackendConnectionState = BackendConnectionState.Disconnected,
    val showApiSheet: Boolean = false,
    val apiSheetAuthMode: AuthMode = AuthMode.SECURE_BACKEND,
    val backendUrlInput: String = "",
    val backendSessionTokenInput: String = "",
    val apiSheetHost: GraphHost = GraphHost.INSTAGRAM,
    val apiSheetTokenInput: String = "",
    val apiSheetIgUserIdInput: String = "",
    val batchDownloadState: BatchDownloadState = BatchDownloadState.Idle,
    val statusBannerMessage: String? = null
) {
    val selectedItems: List<MediaItem>
        get() = items.filter { it.isSelected }

    val selectedCount: Int
        get() = selectedItems.size

    val selectedKnownBytes: Long
        get() = selectedItems.filter { it.contentLengthBytes > 0L }.sumOf { it.contentLengthBytes }

    val allSelected: Boolean
        get() = items.isNotEmpty() && items.all { it.isSelected }

    val someSelected: Boolean
        get() = items.any { it.isSelected } && !allSelected

    val isBatchDownloading: Boolean
        get() = batchDownloadState is BatchDownloadState.Running

    val isAnyAuthorizedConnected: Boolean
        get() = backendConnection is BackendConnectionState.Connected || apiConnection is ApiConnectionState.Connected
}
