package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ApiConnectionState
import com.example.data.model.ApiLimitationNotice
import com.example.data.model.AuthMode
import com.example.data.model.BackendConnectionState
import com.example.data.model.BatchDownloadState
import com.example.data.model.GraphHost
import com.example.data.model.InputMode
import com.example.data.model.ItemDownloadStatus
import com.example.data.model.MediaItem
import com.example.data.model.ReelGrabUiState
import com.example.data.model.UrlProbeError
import com.example.data.network.AuthorizedBackendRepository
import com.example.data.network.GraphResult
import com.example.data.network.InstagramGraphRepository
import com.example.data.network.MediaDownloadRepository
import com.example.data.network.ParsedDirectUrl
import com.example.data.network.ParsedProfileInput
import com.example.data.network.ProbeResult
import com.example.data.network.UrlValidator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.TimeUnit

class ReelGrabViewModel(application: Application) : AndroidViewModel(application) {

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val backendRepository = AuthorizedBackendRepository(okHttpClient)
    private val graphRepository = InstagramGraphRepository(okHttpClient)
    private val mediaRepository = MediaDownloadRepository(application.applicationContext, okHttpClient)

    private val _uiState = MutableStateFlow(ReelGrabUiState())
    val uiState: StateFlow<ReelGrabUiState> = _uiState.asStateFlow()

    private var batchJob: Job? = null
    private val singleJobs = mutableMapOf<String, Job>()

    fun setInputMode(mode: InputMode) {
        _uiState.update {
            it.copy(
                inputMode = mode,
                inputError = null,
                limitationNotice = if (mode == InputMode.DIRECT_URLS) null else it.limitationNotice
            )
        }
    }

    fun onProfileUrlChange(value: String) {
        _uiState.update { it.copy(profileUrlInput = value, inputError = null) }
    }

    fun onDirectUrlsChange(value: String) {
        _uiState.update { it.copy(directUrlsInput = value, inputError = null) }
    }

    fun clearCurrentInput() {
        _uiState.update { state ->
            when (state.inputMode) {
                InputMode.PROFILE -> state.copy(profileUrlInput = "", inputError = null, limitationNotice = null)
                InputMode.DIRECT_URLS -> state.copy(directUrlsInput = "", inputError = null, probeErrors = emptyList())
            }
        }
    }

    fun openApiSheet(preferredMode: AuthMode? = null) {
        _uiState.update {
            it.copy(
                showApiSheet = true,
                apiSheetAuthMode = preferredMode ?: it.apiSheetAuthMode
            )
        }
    }

    fun closeApiSheet() {
        _uiState.update { it.copy(showApiSheet = false) }
    }

    fun onAuthModeChange(mode: AuthMode) {
        _uiState.update { it.copy(apiSheetAuthMode = mode) }
    }

    fun onBackendUrlChange(url: String) {
        _uiState.update { it.copy(backendUrlInput = url) }
    }

    fun onBackendSessionTokenChange(token: String) {
        _uiState.update { it.copy(backendSessionTokenInput = token) }
    }

    fun onApiHostChange(host: GraphHost) {
        _uiState.update { it.copy(apiSheetHost = host) }
    }

    fun onApiTokenChange(token: String) {
        _uiState.update { it.copy(apiSheetTokenInput = token) }
    }

    fun onApiIgUserIdChange(userId: String) {
        _uiState.update { it.copy(apiSheetIgUserIdInput = userId) }
    }

    fun verifyAndConnectBackend() {
        val current = _uiState.value
        val rawUrl = current.backendUrlInput.trim()
        val sessionToken = current.backendSessionTokenInput.trim().ifEmpty { null }

        _uiState.update { it.copy(backendConnection = BackendConnectionState.Verifying) }

        viewModelScope.launch {
            when (val result = backendRepository.verifyBackend(rawUrl, sessionToken)) {
                is GraphResult.Success -> {
                    val info = result.data
                    val statusMsg = if (!info.authorizedUsername.isNullOrBlank()) {
                        "Connected to secure backend (@${info.authorizedUsername})."
                    } else if (info.isMetaAuthorized) {
                        "Connected to secure backend (Meta API authorized)."
                    } else {
                        "Connected to backend. Authorize your Instagram account on the server to fetch Reels."
                    }
                    _uiState.update {
                        it.copy(
                            backendConnection = BackendConnectionState.Connected(
                                baseUrl = info.baseUrl,
                                authorizedUsername = info.authorizedUsername,
                                accountType = info.accountType,
                                isMetaAuthorized = info.isMetaAuthorized,
                                sessionToken = sessionToken
                            ),
                            profileUrlInput = if (it.profileUrlInput.isBlank() && !info.authorizedUsername.isNullOrBlank()) {
                                "https://www.instagram.com/${info.authorizedUsername}/"
                            } else it.profileUrlInput,
                            limitationNotice = null,
                            showApiSheet = false,
                            statusBannerMessage = statusMsg
                        )
                    }
                }

                is GraphResult.Failure -> {
                    _uiState.update {
                        it.copy(backendConnection = BackendConnectionState.Error(result.message))
                    }
                }
            }
        }
    }

    fun disconnectBackend() {
        _uiState.update {
            it.copy(
                backendConnection = BackendConnectionState.Disconnected,
                backendSessionTokenInput = "",
                showApiSheet = false,
                statusBannerMessage = "Backend connection cleared from memory."
            )
        }
    }

    fun verifyAndConnectApi() {
        val current = _uiState.value
        val host = current.apiSheetHost
        val token = current.apiSheetTokenInput.trim()
        val igUserId = current.apiSheetIgUserIdInput.trim()

        if (token.isEmpty()) {
            _uiState.update {
                it.copy(apiConnection = ApiConnectionState.Error("Paste a valid Meta Graph API access token."))
            }
            return
        }

        _uiState.update { it.copy(apiConnection = ApiConnectionState.Verifying) }

        viewModelScope.launch {
            when (val result = graphRepository.verifyToken(host, token, igUserId)) {
                is GraphResult.Success -> {
                    val info = result.data
                    _uiState.update {
                        it.copy(
                            apiConnection = ApiConnectionState.Connected(
                                username = info.username,
                                userId = info.userId,
                                accountType = info.accountType,
                                host = host,
                                accessToken = token
                            ),
                            profileUrlInput = it.profileUrlInput.ifBlank {
                                "https://www.instagram.com/${info.username}/"
                            },
                            limitationNotice = null,
                            showApiSheet = false,
                            statusBannerMessage = "Connected to @${info.username} via ${host.label}"
                        )
                    }
                }

                is GraphResult.Failure -> {
                    _uiState.update {
                        it.copy(apiConnection = ApiConnectionState.Error(result.message))
                    }
                }
            }
        }
    }

    fun disconnectApi() {
        _uiState.update {
            it.copy(
                apiConnection = ApiConnectionState.Disconnected,
                apiSheetTokenInput = "",
                apiSheetIgUserIdInput = "",
                showApiSheet = false,
                statusBannerMessage = "Graph API token cleared from memory."
            )
        }
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    fun dismissProbeErrors() {
        _uiState.update { it.copy(probeErrors = emptyList()) }
    }

    fun handleSharedText(sharedText: String) {
        val url = UrlValidator.extractFirstHttpUrl(sharedText) ?: sharedText.trim()
        if (url.isBlank()) return

        if (UrlValidator.isInstagramUrl(url)) {
            when (val parsed = UrlValidator.parseInstagramProfile(url)) {
                is ParsedProfileInput.Valid -> {
                    _uiState.update {
                        it.copy(
                            inputMode = InputMode.PROFILE,
                            profileUrlInput = parsed.canonicalUrl,
                            inputError = null,
                            statusBannerMessage = "Loaded shared Instagram profile URL."
                        )
                    }
                }

                is ParsedProfileInput.Invalid -> {
                    _uiState.update { state ->
                        val updated = if (state.directUrlsInput.isBlank()) url else "${state.directUrlsInput.trimEnd()}\n$url"
                        state.copy(
                            inputMode = InputMode.DIRECT_URLS,
                            directUrlsInput = updated,
                            inputError = null,
                            statusBannerMessage = "Added shared Reel URL. Tap Load URLs to check authorized access."
                        )
                    }
                }
            }
        } else {
            _uiState.update { state ->
                val updated = if (state.directUrlsInput.isBlank()) url else "${state.directUrlsInput.trimEnd()}\n$url"
                state.copy(
                    inputMode = InputMode.DIRECT_URLS,
                    directUrlsInput = updated,
                    inputError = null,
                    statusBannerMessage = "Added shared URL. Tap Load URLs to verify."
                )
            }
        }
    }

    fun fetchProfileReels() {
        val current = _uiState.value
        val parsed = UrlValidator.parseInstagramProfile(current.profileUrlInput)

        if (parsed is ParsedProfileInput.Invalid) {
            _uiState.update { it.copy(inputError = parsed.reason, limitationNotice = null) }
            return
        }

        val profile = parsed as ParsedProfileInput.Valid

        // Prefer the secure backend when connected so OAuth secrets stay server-side.
        val backend = current.backendConnection
        if (backend is BackendConnectionState.Connected) {
            _uiState.update {
                it.copy(
                    profileUrlInput = profile.canonicalUrl,
                    isFetching = true,
                    inputError = null,
                    limitationNotice = null,
                    probeErrors = emptyList()
                )
            }
            viewModelScope.launch {
                when (val result = backendRepository.fetchProfileReels(
                    baseUrl = backend.baseUrl,
                    sessionToken = backend.sessionToken,
                    profileUrl = profile.canonicalUrl,
                    username = profile.username
                )) {
                    is GraphResult.Success -> {
                        val fetched = result.data
                        _uiState.update {
                            it.copy(
                                isFetching = false,
                                items = fetched,
                                statusBannerMessage = if (fetched.isEmpty()) {
                                    "Your authorized backend returned 0 downloadable Reels for @${profile.username}."
                                } else {
                                    "Loaded ${fetched.size} authorized video(s) via secure backend."
                                }
                            )
                        }
                    }

                    is GraphResult.Failure -> {
                        _uiState.update {
                            it.copy(
                                isFetching = false,
                                inputError = result.message
                            )
                        }
                    }
                }
            }
            return
        }

        // Fall back to direct Meta Graph API token if the user connected one in memory.
        val connection = current.apiConnection
        if (connection !is ApiConnectionState.Connected) {
            _uiState.update {
                it.copy(
                    profileUrlInput = profile.canonicalUrl,
                    inputError = null,
                    limitationNotice = ApiLimitationNotice(
                        title = "Authorized backend or API required",
                        detail = "Instagram restricts profile-wide Reel retrieval for @${profile.username} to official Meta Graph API authorization for accounts you own or manage. " +
                            "ReelGrab never scrapes profiles or bypasses privacy controls. Connect your secure authorized backend (recommended), connect a Meta Graph API token, or use the Direct URLs tab.",
                        requestedProfileUrl = profile.canonicalUrl,
                        requestedUsername = profile.username,
                        showConnectApiAction = true,
                        showSwitchToDirectAction = true
                    )
                )
            }
            return
        }

        val connectedUser = connection.username.lowercase(Locale.ROOT)
        if (connectedUser != profile.username.lowercase(Locale.ROOT) && connectedUser != connection.userId) {
            _uiState.update {
                it.copy(
                    profileUrlInput = profile.canonicalUrl,
                    inputError = null,
                    limitationNotice = ApiLimitationNotice(
                        title = "Token belongs to @${connection.username}",
                        detail = "Official Meta Graph API tokens can only retrieve Reels for the authorized account (@${connection.username}), not @${profile.username}. " +
                            "Enter @${connection.username} to fetch your Reels, connect a different account, or switch to Direct URLs.",
                        requestedProfileUrl = profile.canonicalUrl,
                        requestedUsername = profile.username,
                        showConnectApiAction = true,
                        showSwitchToDirectAction = true
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                profileUrlInput = profile.canonicalUrl,
                isFetching = true,
                inputError = null,
                limitationNotice = null,
                probeErrors = emptyList()
            )
        }

        viewModelScope.launch {
            when (val result = graphRepository.fetchAuthorizedReels(connection.host, connection.userId, connection.accessToken)) {
                is GraphResult.Success -> {
                    val fetched = result.data
                    _uiState.update {
                        it.copy(
                            isFetching = false,
                            items = fetched,
                            statusBannerMessage = if (fetched.isEmpty()) {
                                "No downloadable Reels or Videos were returned by the Meta Graph API for @${connection.username}."
                            } else {
                                "Loaded ${fetched.size} authorized video(s) from @${connection.username}."
                            }
                        )
                    }
                }

                is GraphResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isFetching = false,
                            inputError = result.message
                        )
                    }
                }
            }
        }
    }

    fun fetchDirectUrls() {
        val current = _uiState.value
        val urls = UrlValidator.extractUrlsFromMultiline(current.directUrlsInput)
        if (urls.isEmpty()) {
            _uiState.update { it.copy(inputError = "Paste one or more Instagram Reel or HTTPS video URLs first.") }
            return
        }

        val limitedUrls = urls.take(25)
        val instagramReelUrls = mutableListOf<String>()
        val directCandidateUrls = mutableListOf<String>()

        limitedUrls.forEach { url ->
            when (UrlValidator.classifyDirectUrl(url)) {
                is ParsedDirectUrl.InstagramWebpage -> instagramReelUrls.add(url)
                else -> directCandidateUrls.add(url)
            }
        }

        _uiState.update {
            it.copy(
                isFetching = true,
                inputError = null,
                probeErrors = emptyList(),
                limitationNotice = null
            )
        }

        viewModelScope.launch {
            val validItems = mutableListOf<MediaItem>()
            val errors = mutableListOf<UrlProbeError>()

            // 1. Resolve direct HTTPS video URLs via HTTP HEAD / Range probe.
            if (directCandidateUrls.isNotEmpty()) {
                val results = coroutineScope {
                    directCandidateUrls.map { url ->
                        async { mediaRepository.probeDirectUrl(url) }
                    }.awaitAll()
                }
                results.forEach { res ->
                    when (res) {
                        is ProbeResult.Valid -> validItems.add(res.item)
                        is ProbeResult.Invalid -> errors.add(
                            UrlProbeError(
                                url = res.url,
                                reason = res.reason,
                                isInstagramWebpage = res.isInstagramWebpage
                            )
                        )
                    }
                }
            }

            // 2. Resolve Instagram Reel URLs strictly through authorized channels.
            if (instagramReelUrls.isNotEmpty()) {
                val backend = current.backendConnection
                val graphConn = current.apiConnection

                when {
                    backend is BackendConnectionState.Connected -> {
                        when (val res = backendRepository.resolveReelUrls(
                            baseUrl = backend.baseUrl,
                            sessionToken = backend.sessionToken,
                            urls = instagramReelUrls
                        )) {
                            is GraphResult.Success -> {
                                validItems.addAll(res.data.items)
                                errors.addAll(res.data.errors)
                            }
                            is GraphResult.Failure -> {
                                instagramReelUrls.forEach { url ->
                                    errors.add(UrlProbeError(url, res.message, isInstagramWebpage = true))
                                }
                            }
                        }
                    }

                    graphConn is ApiConnectionState.Connected -> {
                        // Match pasted Reel shortcodes strictly against the user's own authorized Graph API media.
                        when (val mediaRes = graphRepository.fetchAuthorizedReels(graphConn.host, graphConn.userId, graphConn.accessToken)) {
                            is GraphResult.Success -> {
                                val byCode = mediaRes.data.mapNotNull { item ->
                                    val code = item.permalink?.let { UrlValidator.extractInstagramShortcode(it) }
                                    if (code != null) code to item else null
                                }.toMap()

                                instagramReelUrls.forEach { url ->
                                    val code = UrlValidator.extractInstagramShortcode(url)
                                    val matched = if (code != null) byCode[code] else null
                                    if (matched != null) {
                                        validItems.add(matched)
                                    } else {
                                        errors.add(
                                            UrlProbeError(
                                                url = url,
                                                reason = "Not found in @${graphConn.username}'s authorized Meta Graph API media. Only Reels owned/authorized by your connected account can be fetched.",
                                                isInstagramWebpage = true
                                            )
                                        )
                                    }
                                }
                            }
                            is GraphResult.Failure -> {
                                instagramReelUrls.forEach { url ->
                                    errors.add(UrlProbeError(url, mediaRes.message, isInstagramWebpage = true))
                                }
                            }
                        }
                    }

                    else -> {
                        instagramReelUrls.forEach { url ->
                            errors.add(
                                UrlProbeError(
                                    url = url,
                                    reason = "Instagram Reel URLs require your authorized backend or official Meta Graph API connection. ReelGrab never scrapes or bypasses Instagram restrictions.",
                                    isInstagramWebpage = true
                                )
                            )
                        }
                    }
                }
            }

            val cappedWarning = if (urls.size > 25) {
                listOf(UrlProbeError("Batch limit", "Only the first 25 URLs were checked in one batch."))
            } else emptyList()

            _uiState.update { state ->
                val existingIds = state.items.mapTo(mutableSetOf()) { it.id }
                val newOnes = validItems.filter { it.id !in existingIds }
                val combined = newOnes + state.items
                val allErrors = errors + cappedWarning
                state.copy(
                    isFetching = false,
                    items = combined,
                    probeErrors = allErrors,
                    statusBannerMessage = if (validItems.isNotEmpty()) {
                        "Verified ${newOnes.size} authorized video(s)." +
                            if (allErrors.isNotEmpty()) " ${allErrors.size} unavailable." else ""
                    } else null
                )
            }
        }
    }

    fun toggleItemSelection(id: String) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == id) item.copy(isSelected = !item.isSelected) else item
                }
            )
        }
    }

    fun toggleSelectAll() {
        _uiState.update { state ->
            val selectAll = !state.allSelected
            state.copy(
                items = state.items.map { it.copy(isSelected = selectAll) }
            )
        }
    }

    fun removeItem(id: String) {
        singleJobs.remove(id)?.cancel()
        _uiState.update { state ->
            state.copy(items = state.items.filterNot { it.id == id })
        }
    }

    fun clearItems() {
        singleJobs.values.forEach { it.cancel() }
        singleJobs.clear()
        _uiState.update { it.copy(items = emptyList()) }
    }

    fun downloadSingleItem(id: String) {
        if (_uiState.value.isBatchDownloading) return
        val item = _uiState.value.items.firstOrNull { it.id == id } ?: return

        singleJobs[id]?.cancel()
        updateItemStatus(id, ItemDownloadStatus.Downloading(0L, item.contentLengthBytes))

        val job = viewModelScope.launch {
            try {
                val result = mediaRepository.downloadSingleItem(item) { bytes, total ->
                    updateItemStatus(id, ItemDownloadStatus.Downloading(bytes, total))
                }
                result.fold(
                    onSuccess = { saved ->
                        updateItemStatus(
                            id,
                            ItemDownloadStatus.Completed(
                                savedUri = saved.uri,
                                savedDisplayName = saved.displayName,
                                mimeType = saved.mimeType,
                                bytesWritten = saved.bytesWritten,
                                packagedInZip = false
                            )
                        )
                    },
                    onFailure = { error ->
                        updateItemStatus(
                            id,
                            ItemDownloadStatus.Failed(error.localizedMessage ?: "Download failed.")
                        )
                    }
                )
            } catch (_: CancellationException) {
                updateItemStatus(id, ItemDownloadStatus.Idle)
            } finally {
                singleJobs.remove(id)
            }
        }
        singleJobs[id] = job
    }

    fun downloadSelectedAsZip() {
        val selected = _uiState.value.selectedItems
        if (selected.isEmpty() || _uiState.value.isBatchDownloading) return

        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    batchDownloadState = BatchDownloadState.Running(
                        isZip = true,
                        currentIndex = 1,
                        totalCount = selected.size,
                        currentTitle = selected.first().title,
                        currentBytes = 0L,
                        currentTotalBytes = selected.first().contentLengthBytes,
                        overallProgress = 0f
                    )
                )
            }

            try {
                val result = mediaRepository.downloadAsZip(
                    items = selected,
                    onItemStatus = { itemId, status -> updateItemStatus(itemId, status) }
                ) { idx, total, title, bytes, itemTotal, overall ->
                    _uiState.update {
                        it.copy(
                            batchDownloadState = BatchDownloadState.Running(
                                isZip = true,
                                currentIndex = idx,
                                totalCount = total,
                                currentTitle = title,
                                currentBytes = bytes,
                                currentTotalBytes = itemTotal,
                                overallProgress = overall
                            )
                        )
                    }
                }

                result.fold(
                    onSuccess = { zip ->
                        val uri = zip.uri
                        if (uri != null) {
                            _uiState.update {
                                it.copy(
                                    batchDownloadState = BatchDownloadState.Completed(
                                        isZip = true,
                                        savedUri = uri,
                                        displayName = zip.displayName,
                                        mimeType = "application/zip",
                                        succeededCount = zip.succeededCount,
                                        failedItems = zip.failedItems,
                                        totalBytesWritten = zip.totalBytesWritten
                                    )
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(batchDownloadState = BatchDownloadState.Failed("Failed to finalize ZIP archive."))
                            }
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                batchDownloadState = BatchDownloadState.Failed(
                                    error.localizedMessage ?: "ZIP download failed."
                                )
                            )
                        }
                    }
                )
            } catch (_: CancellationException) {
                _uiState.update { it.copy(batchDownloadState = BatchDownloadState.Cancelled) }
            }
        }
    }

    fun downloadSelectedIndividually() {
        val selected = _uiState.value.selectedItems
        if (selected.isEmpty() || _uiState.value.isBatchDownloading) return

        if (selected.size == 1) {
            downloadSingleItem(selected.first().id)
            return
        }

        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            var succeeded = 0
            var totalWritten = 0L
            var lastUri: android.net.Uri? = null
            var lastName = ""
            var lastMime = "video/mp4"
            val failed = mutableListOf<Pair<String, String>>()

            try {
                selected.forEachIndexed { index, item ->
                    updateItemStatus(item.id, ItemDownloadStatus.Downloading(0L, item.contentLengthBytes))
                    _uiState.update {
                        it.copy(
                            batchDownloadState = BatchDownloadState.Running(
                                isZip = false,
                                currentIndex = index + 1,
                                totalCount = selected.size,
                                currentTitle = item.title,
                                currentBytes = 0L,
                                currentTotalBytes = item.contentLengthBytes,
                                overallProgress = index.toFloat() / selected.size.toFloat()
                            )
                        )
                    }

                    val result = mediaRepository.downloadSingleItem(item) { bytes, total ->
                        updateItemStatus(item.id, ItemDownloadStatus.Downloading(bytes, total))
                        val frac = if (total > 0L) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0.5f
                        val overall = ((index + frac) / selected.size.toFloat()).coerceIn(0f, 1f)
                        _uiState.update {
                            it.copy(
                                batchDownloadState = BatchDownloadState.Running(
                                    isZip = false,
                                    currentIndex = index + 1,
                                    totalCount = selected.size,
                                    currentTitle = item.title,
                                    currentBytes = bytes,
                                    currentTotalBytes = total,
                                    overallProgress = overall
                                )
                            )
                        }
                    }

                    result.fold(
                        onSuccess = { saved ->
                            succeeded++
                            totalWritten += saved.bytesWritten
                            lastUri = saved.uri
                            lastName = saved.displayName
                            lastMime = saved.mimeType
                            updateItemStatus(
                                item.id,
                                ItemDownloadStatus.Completed(
                                    savedUri = saved.uri,
                                    savedDisplayName = saved.displayName,
                                    mimeType = saved.mimeType,
                                    bytesWritten = saved.bytesWritten,
                                    packagedInZip = false
                                )
                            )
                        },
                        onFailure = { error ->
                            val msg = error.localizedMessage ?: "Download failed"
                            failed.add(item.title to msg)
                            updateItemStatus(item.id, ItemDownloadStatus.Failed(msg))
                        }
                    )
                }

                val finalUri = lastUri
                if (succeeded > 0 && finalUri != null) {
                    _uiState.update {
                        it.copy(
                            batchDownloadState = BatchDownloadState.Completed(
                                isZip = false,
                                savedUri = finalUri,
                                displayName = lastName,
                                mimeType = lastMime,
                                succeededCount = succeeded,
                                failedItems = failed,
                                totalBytesWritten = totalWritten
                            )
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            batchDownloadState = BatchDownloadState.Failed(
                                failed.firstOrNull()?.second ?: "All selected downloads failed."
                            )
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(batchDownloadState = BatchDownloadState.Cancelled) }
            }
        }
    }

    fun cancelBatchDownload() {
        batchJob?.cancel()
        batchJob = null
    }

    fun dismissBatchState() {
        _uiState.update { it.copy(batchDownloadState = BatchDownloadState.Idle) }
    }

    fun showStoragePermissionError() {
        _uiState.update {
            it.copy(
                batchDownloadState = BatchDownloadState.Failed(
                    "Storage permission is required on Android 9 and older to save videos to Downloads."
                )
            )
        }
    }

    private fun updateItemStatus(id: String, status: ItemDownloadStatus) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == id) item.copy(downloadStatus = status) else item
                }
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        batchJob?.cancel()
        singleJobs.values.forEach { it.cancel() }
    }
}
