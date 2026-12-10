package com.chatposter.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdaterTest {

    @Test
    fun semverComparisonHandlesPrefixesAndSuffixes() {
        assertTrue(isNewerVersion("v1.0.12", "1.0.11"))
        assertTrue(isNewerVersion("1.1.0", "1.0.11"))
        assertTrue(isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(isNewerVersion("v1.0.12", "1.0.11-debug"))

        assertFalse(isNewerVersion("v1.0.11", "1.0.11"))
        assertFalse(isNewerVersion("v1.0.10", "1.0.11"))
        assertFalse(isNewerVersion("v1.0.11", "1.0.11-debug"))
    }

    @Test
    fun parseGitHubReleaseSelectsMatchingPlatformAsset() {
        val json = """
            {
              "tag_name": "v1.0.12",
              "html_url": "https://github.com/VladLerkin/chat-poster/releases/tag/v1.0.12",
              "body": "### Что нового\n- Автообновление",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "ChatPoster-1.0.12.dmg",
                  "browser_download_url": "https://example.com/ChatPoster-1.0.12.dmg",
                  "size": 52428800
                },
                {
                  "name": "ChatPoster-1.0.12.msi",
                  "browser_download_url": "https://example.com/ChatPoster-1.0.12.msi",
                  "size": 48000000
                },
                {
                  "name": "androidApp-release.apk",
                  "browser_download_url": "https://example.com/androidApp-release.apk",
                  "size": 25000000
                }
              ]
            }
        """.trimIndent()

        val macUpdate = parseGitHubRelease(json, "1.0.11", listOf(".dmg"))
        assertNotNull(macUpdate)
        assertEquals("1.0.12", macUpdate.version)
        assertEquals("ChatPoster-1.0.12.dmg", macUpdate.asset?.name)
        assertEquals(52428800L, macUpdate.asset?.sizeBytes)

        val androidUpdate = parseGitHubRelease(json, "1.0.11", listOf(".apk"))
        assertNotNull(androidUpdate)
        assertEquals("androidApp-release.apk", androidUpdate.asset?.name)

        // Already up to date -> null
        assertNull(parseGitHubRelease(json, "1.0.12", listOf(".dmg")))
    }

    @Test
    fun parseGitHubReleaseSkipsDraftsAndPrereleases() {
        val prereleaseJson = """
            {
              "tag_name": "v1.0.13-rc1",
              "html_url": "https://github.com/VladLerkin/chat-poster/releases/tag/v1.0.13-rc1",
              "draft": false,
              "prerelease": true,
              "assets": []
            }
        """.trimIndent()
        assertNull(parseGitHubRelease(prereleaseJson, "1.0.11", listOf(".dmg")))
    }
}
