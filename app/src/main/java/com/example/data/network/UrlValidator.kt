package com.example.data.network

import java.net.URI
import java.util.Locale

sealed interface ParsedProfileInput {
    data class Valid(
        val username: String,
        val canonicalUrl: String
    ) : ParsedProfileInput
    data class Invalid(val reason: String) : ParsedProfileInput
}

sealed interface ParsedDirectUrl {
    data class ValidHttps(val normalizedUrl: String, val host: String) : ParsedDirectUrl
    data class InstagramWebpage(val url: String, val kind: String, val shortcode: String?) : ParsedDirectUrl
    data class InsecureHttp(val url: String) : ParsedDirectUrl
    data class Invalid(val url: String, val reason: String) : ParsedDirectUrl
}

sealed interface ValidatedBackendUrl {
    data class Valid(val baseUrl: String, val host: String) : ValidatedBackendUrl
    data class Invalid(val reason: String) : ValidatedBackendUrl
}

object UrlValidator {

    private val reservedInstagramPaths = setOf(
        "reel", "reels", "p", "tv", "stories", "explore",
        "accounts", "direct", "about", "developer", "legal",
        "privacy", "terms", "help", "session", "directory",
        "audio", "ar", "s", "share"
    )

    private val usernameRegex = Regex("^[A-Za-z0-9._]{1,30}$")
    private val shortcodeRegex = Regex("^[A-Za-z0-9_-]{5,32}$")

    fun parseInstagramProfile(rawInput: String): ParsedProfileInput {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ParsedProfileInput.Invalid("Enter an Instagram profile URL or @username.")
        }

        if (!trimmed.contains('/') && !trimmed.contains(':')) {
            val handle = trimmed.removePrefix("@").trim()
            return if (usernameRegex.matches(handle)) {
                ParsedProfileInput.Valid(
                    username = handle.lowercase(Locale.ROOT),
                    canonicalUrl = "https://www.instagram.com/${handle.lowercase(Locale.ROOT)}/"
                )
            } else {
                ParsedProfileInput.Invalid("Enter a valid Instagram username (letters, numbers, periods, or underscores).")
            }
        }

        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = runCatching { URI(withScheme) }.getOrNull()
            ?: return ParsedProfileInput.Invalid("Enter a valid Instagram profile URL.")

        if (!uri.userInfo.isNullOrEmpty()) {
            return ParsedProfileInput.Invalid("Profile URL must not contain embedded credentials.")
        }

        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val isInstagramHost = host == "instagram.com" ||
            host == "www.instagram.com" ||
            host == "m.instagram.com" ||
            host == "instagr.am"

        if (!isInstagramHost) {
            return ParsedProfileInput.Invalid("Only instagram.com profile URLs are supported here. Use the Direct URLs tab for other links.")
        }

        val segments = uri.path.orEmpty()
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (segments.isEmpty()) {
            return ParsedProfileInput.Invalid("Include a username in the URL, e.g. instagram.com/username/")
        }

        val first = segments.first().lowercase(Locale.ROOT)
        if (first in reservedInstagramPaths) {
            return ParsedProfileInput.Invalid(
                "This is a single Instagram $first link, not a profile URL. Paste it in the Direct URLs tab instead."
            )
        }

        if (!usernameRegex.matches(first)) {
            return ParsedProfileInput.Invalid("Could not read a valid username from that profile URL.")
        }

        return ParsedProfileInput.Valid(
            username = first,
            canonicalUrl = "https://www.instagram.com/$first/"
        )
    }

    fun validateBackendBaseUrl(rawInput: String): ValidatedBackendUrl {
        val trimmed = rawInput.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return ValidatedBackendUrl.Invalid("Enter your authorized backend HTTPS URL.")
        }
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return ValidatedBackendUrl.Invalid("Backend URL must use HTTPS (https://) to protect authorization tokens.")
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return ValidatedBackendUrl.Invalid("Malformed backend URL.")

        if (!uri.userInfo.isNullOrEmpty()) {
            return ValidatedBackendUrl.Invalid("Backend URL must not include embedded credentials.")
        }

        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty() || !host.contains('.')) {
            return ValidatedBackendUrl.Invalid("Enter a valid public domain for your backend.")
        }

        if (isDisallowedPrivateHost(host)) {
            return ValidatedBackendUrl.Invalid("Private, loopback, or link-local addresses are not allowed for the backend URL.")
        }

        val portPart = if (uri.port != -1 && uri.port != 443) ":${uri.port}" else ""
        val pathPart = uri.rawPath.orEmpty().trimEnd('/')
        val canonical = "https://$host$portPart$pathPart"
        return ValidatedBackendUrl.Valid(baseUrl = canonical, host = host)
    }

    private fun isDisallowedPrivateHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host == "::1" || host == "[::1]") {
            return true
        }
        val ipv4Match = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(host)
            ?: return false
        val octets = ipv4Match.groupValues.drop(1).map { it.toIntOrNull() ?: return true }
        val (a, b) = octets[0] to octets[1]
        return a == 127 ||
            a == 10 ||
            a == 0 ||
            (a == 169 && b == 254) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
    }

    fun extractUrlsFromMultiline(rawInput: String): List<String> {
        return rawInput
            .split(Regex("[\\r\\n,\\s]+"))
            .map { it.trim().trimEnd(')', ']', '>', ';') }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    fun classifyDirectUrl(rawUrl: String): ParsedDirectUrl {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return ParsedDirectUrl.Invalid(rawUrl, "Empty URL.")
        }

        if (trimmed.startsWith("http://", ignoreCase = true)) {
            return ParsedDirectUrl.InsecureHttp(trimmed)
        }

        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return ParsedDirectUrl.Invalid(trimmed, "URL must start with https://")
        }

        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return ParsedDirectUrl.Invalid(trimmed, "Malformed URL syntax.")

        if (!uri.userInfo.isNullOrEmpty()) {
            return ParsedDirectUrl.Invalid(trimmed, "URL must not include embedded credentials.")
        }

        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty() || !host.contains('.')) {
            return ParsedDirectUrl.Invalid(trimmed, "Missing valid domain name.")
        }

        if (host == "instagram.com" || host == "www.instagram.com" || host == "m.instagram.com" || host == "instagr.am") {
            val path = uri.path?.lowercase(Locale.ROOT).orEmpty()
            val kind = when {
                path.startsWith("/reel") -> "Reel"
                path.startsWith("/p/") -> "post"
                path.startsWith("/stories/") -> "story"
                path.startsWith("/tv/") -> "video"
                else -> "page"
            }
            val shortcode = extractInstagramShortcode(trimmed)
            return ParsedDirectUrl.InstagramWebpage(trimmed, kind, shortcode)
        }

        return ParsedDirectUrl.ValidHttps(normalizedUrl = trimmed, host = host)
    }

    fun extractInstagramShortcode(rawUrl: String): String? {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (host != "instagram.com" && host != "www.instagram.com" && host != "m.instagram.com" && host != "instagr.am") {
            return null
        }
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }
        if (segments.size >= 2) {
            val kind = segments[0].lowercase(Locale.ROOT)
            val code = segments[1]
            if ((kind == "reel" || kind == "reels" || kind == "p" || kind == "tv") && shortcodeRegex.matches(code)) {
                return code
            }
        }
        return null
    }

    fun isInstagramUrl(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        return lower.contains("instagram.com/") || lower.contains("instagr.am/")
    }

    fun extractFirstHttpUrl(text: String): String? {
        val regex = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)
        return regex.find(text)?.value?.trimEnd('.', ',', ')', ']')
    }

    fun sanitizeFilename(rawName: String, fallbackExtension: String = "mp4"): String {
        val cleaned = rawName
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '.')

        val base = cleaned.ifEmpty { "reel_${System.currentTimeMillis()}" }
        val safeExt = fallbackExtension.trimStart('.').lowercase(Locale.ROOT).ifEmpty { "mp4" }

        val hasKnownVideoExt = base.endsWith(".mp4", ignoreCase = true) ||
            base.endsWith(".mov", ignoreCase = true) ||
            base.endsWith(".webm", ignoreCase = true) ||
            base.endsWith(".m4v", ignoreCase = true)

        val finalName = if (hasKnownVideoExt) base else "$base.$safeExt"
        return if (finalName.length > 96) {
            val ext = finalName.substringAfterLast('.')
            "${finalName.take(90 - ext.length)}.$ext"
        } else {
            finalName
        }
    }

    fun extensionForMimeType(mimeType: String?): String {
        return when (mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)) {
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/quicktime" -> "mov"
            "video/x-m4v" -> "m4v"
            "video/3gpp" -> "3gp"
            else -> "mp4"
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
