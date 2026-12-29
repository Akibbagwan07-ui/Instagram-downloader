package com.example

import com.example.data.network.ParsedDirectUrl
import com.example.data.network.ParsedProfileInput
import com.example.data.network.UrlValidator
import com.example.data.network.ValidatedBackendUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelGrabUrlValidatorTest {

    @Test
    fun parseProfile_acceptsCanonicalInstagramUrl() {
        val result = UrlValidator.parseInstagramProfile("https://www.instagram.com/NatGeo/?hl=en")
        assertTrue(result is ParsedProfileInput.Valid)
        val valid = result as ParsedProfileInput.Valid
        assertEquals("natgeo", valid.username)
        assertEquals("https://www.instagram.com/natgeo/", valid.canonicalUrl)
    }

    @Test
    fun parseProfile_acceptsAtHandle() {
        val result = UrlValidator.parseInstagramProfile("@nasa")
        assertTrue(result is ParsedProfileInput.Valid)
        val valid = result as ParsedProfileInput.Valid
        assertEquals("nasa", valid.username)
        assertEquals("https://www.instagram.com/nasa/", valid.canonicalUrl)
    }

    @Test
    fun parseProfile_rejectsSingleReelPath() {
        val result = UrlValidator.parseInstagramProfile("https://www.instagram.com/reel/ABC123xyz/")
        assertTrue(result is ParsedProfileInput.Invalid)
    }

    @Test
    fun parseProfile_rejectsNonInstagramHost() {
        val result = UrlValidator.parseInstagramProfile("https://example.com/user")
        assertTrue(result is ParsedProfileInput.Invalid)
    }

    @Test
    fun classifyDirectUrl_flagsInstagramWebpageAndShortcode() {
        val result = UrlValidator.classifyDirectUrl("https://www.instagram.com/reel/C9xyz123/?igsh=abc")
        assertTrue(result is ParsedDirectUrl.InstagramWebpage)
        val webpage = result as ParsedDirectUrl.InstagramWebpage
        assertEquals("Reel", webpage.kind)
        assertEquals("C9xyz123", webpage.shortcode)
    }

    @Test
    fun classifyDirectUrl_rejectsEmbeddedCredentials() {
        val result = UrlValidator.classifyDirectUrl("https://user:pass@cdn.example.com/video.mp4")
        assertTrue(result is ParsedDirectUrl.Invalid)
    }

    @Test
    fun classifyDirectUrl_rejectsInsecureHttp() {
        val result = UrlValidator.classifyDirectUrl("http://cdn.example.com/video.mp4")
        assertTrue(result is ParsedDirectUrl.InsecureHttp)
    }

    @Test
    fun classifyDirectUrl_acceptsValidHttps() {
        val result = UrlValidator.classifyDirectUrl("https://cdn.example.com/clips/demo.mp4")
        assertTrue(result is ParsedDirectUrl.ValidHttps)
        assertEquals("cdn.example.com", (result as ParsedDirectUrl.ValidHttps).host)
    }

    @Test
    fun validateBackendBaseUrl_acceptsPublicHttpsAndTrimsSlash() {
        val result = UrlValidator.validateBackendBaseUrl("https://api.reelgrab.example.com/v1/")
        assertTrue(result is ValidatedBackendUrl.Valid)
        assertEquals("https://api.reelgrab.example.com/v1", (result as ValidatedBackendUrl.Valid).baseUrl)
    }

    @Test
    fun validateBackendBaseUrl_rejectsHttpAndPrivateHosts() {
        assertTrue(UrlValidator.validateBackendBaseUrl("http://api.reelgrab.example.com") is ValidatedBackendUrl.Invalid)
        assertTrue(UrlValidator.validateBackendBaseUrl("https://localhost:8443") is ValidatedBackendUrl.Invalid)
        assertTrue(UrlValidator.validateBackendBaseUrl("https://127.0.0.1") is ValidatedBackendUrl.Invalid)
        assertTrue(UrlValidator.validateBackendBaseUrl("https://192.168.1.10") is ValidatedBackendUrl.Invalid)
        assertTrue(UrlValidator.validateBackendBaseUrl("https://10.0.0.5") is ValidatedBackendUrl.Invalid)
        assertTrue(UrlValidator.validateBackendBaseUrl("https://169.254.169.254") is ValidatedBackendUrl.Invalid)
        assertTrue(UrlValidator.validateBackendBaseUrl("https://user:pass@api.example.com") is ValidatedBackendUrl.Invalid)
    }

    @Test
    fun extractInstagramShortcode_matchesReelAndPostPermalinks() {
        assertEquals("C9xyz123", UrlValidator.extractInstagramShortcode("https://www.instagram.com/reel/C9xyz123/?igsh=1"))
        assertEquals("C9xyz123", UrlValidator.extractInstagramShortcode("https://instagram.com/p/C9xyz123/"))
        assertNull(UrlValidator.extractInstagramShortcode("https://example.com/reel/C9xyz123/"))
    }

    @Test
    fun sanitizeFilename_cleansInvalidCharsAndEnsuresExtension() {
        val name = UrlValidator.sanitizeFilename("my clip: 2026/summer?token=abc", "mp4")
        assertTrue(name.endsWith(".mp4"))
        assertTrue(!name.contains(' '))
        assertTrue(!name.contains('?'))
    }

    @Test
    fun extractUrlsFromMultiline_splitsAndDeduplicates() {
        val urls = UrlValidator.extractUrlsFromMultiline(
            "https://a.example/1.mp4\nhttps://b.example/2.mp4, https://a.example/1.mp4"
        )
        assertEquals(listOf("https://a.example/1.mp4", "https://b.example/2.mp4"), urls)
    }

    @Test
    fun formatBytes_formatsSensibly() {
        assertEquals("Unknown size", UrlValidator.formatBytes(-1L))
        assertEquals("512 B", UrlValidator.formatBytes(512L))
        assertEquals("1.5 MB", UrlValidator.formatBytes((1.5 * 1024 * 1024).toLong()))
    }
}
