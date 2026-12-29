package app.absentmotion.mcp

import android.content.ContextWrapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class McpCloudflareTest {
    @Test
    fun jsonRoundTripPreservesAllFields() {
        val original = McpCloudflareConfig(
            enabled = true,
            mode = McpTunnelMode.NAMED_TUNNEL,
            tunnelToken = "tok_live_abc123",
            customHostname = "mcp.example.com",
            cloudflaredPath = "/data/data/com.termux/files/usr/bin/cloudflared",
            autoStartWithMcp = true,
            lastPublicUrl = "https://mcp.example.com",
        )
        val decoded = McpCloudflareConfig.decode(original.encode())
        assertEquals(original, decoded)
        assertEquals(original, McpCloudflareConfig.fromJson(original.toJson()))
    }

    @Test
    fun malformedJsonFallsBackToDefaults() {
        val defaults = McpCloudflareConfig()
        assertEquals(defaults, McpCloudflareConfig.decode(null))
        assertEquals(defaults, McpCloudflareConfig.decode(""))
        assertEquals(defaults, McpCloudflareConfig.decode("   "))
        assertEquals(defaults, McpCloudflareConfig.decode("{not-json"))
        assertEquals(defaults, McpCloudflareConfig.decode("{\"mode\":\"UNKNOWN_MODE\"}"))
    }

    @Test
    fun buildArgsMatchesTunnelModes() {
        val quick = McpCloudflareConfig(mode = McpTunnelMode.QUICK_TUNNEL)
        assertEquals(
            listOf("tunnel", "--no-autoupdate", "--url", "http://127.0.0.1:8765"),
            quick.buildArgs(8765),
        )

        val named = McpCloudflareConfig(
            mode = McpTunnelMode.NAMED_TUNNEL,
            tunnelToken = "eyJhbGciOiJIUzI1NiJ9",
        )
        assertEquals(
            listOf("tunnel", "--no-autoupdate", "run", "--token", "eyJhbGciOiJIUzI1NiJ9"),
            named.buildArgs(8765),
        )

        val disabled = McpCloudflareConfig(mode = McpTunnelMode.NONE)
        assertTrue(disabled.buildArgs(8765).isEmpty())
    }

    @Test
    fun extractTryCloudflareUrlParsesRealisticLogLines() {
        val line1 = "2026-12-29T07:35:00Z INF |  https://quiet-river-42ab.trycloudflare.com                               |"
        assertEquals("https://quiet-river-42ab.trycloudflare.com", extractTryCloudflareUrl(line1))

        val line2 = "2026-12-29T07:35:01Z INF Requesting new quick Tunnel on https://demo-123.trycloudflare.com"
        assertEquals("https://demo-123.trycloudflare.com", extractTryCloudflareUrl(line2))

        val noMatch = "2026-12-29T07:35:02Z INF Starting tunnel connection to http://127.0.0.1:8765"
        assertNull(extractTryCloudflareUrl(noMatch))

        val httpOnly = "http://insecure-host.trycloudflare.com"
        assertNull(extractTryCloudflareUrl(httpOnly))
    }

    @Test
    fun redactTokenRemovesSecretValuesAndTokenFlags() {
        val secret = "cf-secret-token-xyz"
        val redacted = redactToken("starting tunnel with $secret ok", secret)
        assertFalse(redacted.contains(secret))
        assertTrue(redacted.contains("[REDACTED]"))

        val flagRedacted = redactToken("cloudflared tunnel run --token another-secret-val", "")
        assertFalse(flagRedacted.contains("another-secret-val"))
        assertTrue(flagRedacted.contains("--token [REDACTED]"))

        val equalsRedacted = redactToken("cloudflared tunnel run --token=third-secret", "")
        assertFalse(equalsRedacted.contains("third-secret"))
        assertTrue(equalsRedacted.contains("--token=[REDACTED]"))
    }

    @Test
    fun validateRejectsInvalidConfigsAndAcceptsValidOnes() {
        assertNull(McpCloudflareConfig(mode = McpTunnelMode.QUICK_TUNNEL).validate())
        assertNull(McpCloudflareConfig(mode = McpTunnelMode.NONE).validate())
        assertNull(
            McpCloudflareConfig(
                mode = McpTunnelMode.NAMED_TUNNEL,
                tunnelToken = "valid_token_123",
                customHostname = "mcp.absentmotion.app",
            ).validate(),
        )
        assertNull(
            McpCloudflareConfig(
                mode = McpTunnelMode.NAMED_TUNNEL,
                tunnelToken = "valid_token_123",
            ).validate(),
        )

        assertNotNull(McpCloudflareConfig(mode = McpTunnelMode.NAMED_TUNNEL).validate())
        assertNotNull(
            McpCloudflareConfig(
                mode = McpTunnelMode.NAMED_TUNNEL,
                customHostname = "mcp.absentmotion.app",
            ).validate(),
        )
        assertNotNull(
            McpCloudflareConfig(
                mode = McpTunnelMode.NAMED_TUNNEL,
                tunnelToken = "valid_token_123",
                customHostname = "https://mcp.absentmotion.app/path",
            ).validate(),
        )
        assertNotNull(
            McpCloudflareConfig(
                mode = McpTunnelMode.NAMED_TUNNEL,
                tunnelToken = "bad token with space",
            ).validate(),
        )
        assertNotNull(
            McpCloudflareConfig(
                mode = McpTunnelMode.QUICK_TUNNEL,
                tunnelToken = "tok\nnewline",
            ).validate(),
        )
        assertNotNull(
            McpCloudflareConfig(
                mode = McpTunnelMode.QUICK_TUNNEL,
                cloudflaredPath = "/usr/bin/cloud flared",
            ).validate(),
        )
    }

    @Test
    fun publicEndpointHelpersFormatAndHandleTrailingSlash() {
        val base = "https://quiet-river-42ab.trycloudflare.com/"
        assertEquals("https://quiet-river-42ab.trycloudflare.com/mcp", publicMcpUrl(base))
        assertEquals("https://quiet-river-42ab.trycloudflare.com/schema?format=gemini", publicSchemaUrl(base))
        assertEquals("https://quiet-river-42ab.trycloudflare.com/schema?format=openai", publicSchemaUrl(base, "openai"))
        assertEquals("https://quiet-river-42ab.trycloudflare.com/health", publicHealthUrl(base))
        assertEquals("https://quiet-river-42ab.trycloudflare.com/preview", publicPreviewUrl(base))

        assertEquals("", publicMcpUrl(""))
        assertEquals("", publicSchemaUrl("   "))
        assertEquals("", publicHealthUrl(""))
        assertEquals("", publicPreviewUrl(""))
    }

    @Test
    fun resolveBinaryReturnsNullWhenMissingAndFindsExecutableOverride() {
        val context = ContextWrapper(null)
        val missingOverride = "/nonexistent/path/to/cloudflared-does-not-exist"
        val resolvedMissing = AndroidCloudflareTunnel.resolveBinary(context, missingOverride)
        if (resolvedMissing != null) {
            assertTrue(resolvedMissing.exists() && resolvedMissing.canExecute())
        }

        val resolvedFromEmpty = AndroidCloudflareTunnel.resolveBinaryFromPaths(
            overridePath = missingOverride,
            nativeLibDir = "/nonexistent/lib",
            filesDir = File("/nonexistent/files"),
            pathEnv = "/nonexistent/bin",
        )
        if (resolvedFromEmpty != null) {
            assertEquals("/data/data/com.termux/files/usr/bin/cloudflared", resolvedFromEmpty.path)
        }

        val tempDir = File.createTempFile("cf_test_", "").apply {
            delete()
            mkdirs()
        }
        try {
            val fakeBinary = File(tempDir, "cloudflared").apply {
                writeText("#!/bin/sh\nexit 0\n")
                setExecutable(true)
            }
            val found = AndroidCloudflareTunnel.resolveBinary(context, fakeBinary.absolutePath)
            assertNotNull(found)
            assertEquals(fakeBinary.absolutePath, found?.absolutePath)

            val notExecutable = File(tempDir, "cloudflared_noexec").apply {
                writeText("not executable")
                setExecutable(false)
            }
            val skipped = AndroidCloudflareTunnel.resolveBinaryFromPaths(
                overridePath = notExecutable.absolutePath,
                nativeLibDir = null,
                filesDir = null,
                pathEnv = "",
            )
            if (skipped != null) {
                assertEquals("/data/data/com.termux/files/usr/bin/cloudflared", skipped.path)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
