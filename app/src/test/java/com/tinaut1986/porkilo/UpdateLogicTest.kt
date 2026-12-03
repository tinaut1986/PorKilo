package com.tinaut1986.porkilo

import com.tinaut1986.porkilo.update.ReleaseInfo
import com.tinaut1986.porkilo.update.UpdateChannel
import com.tinaut1986.porkilo.update.UpdateLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {

    private fun release(tag: String, prerelease: Boolean = false, draft: Boolean = false, apk: Boolean = true) =
        ReleaseInfo(
            tag = tag,
            isPrerelease = prerelease,
            isDraft = draft,
            apkUrl = if (apk) "https://example.invalid/porkilo-$tag.apk" else null,
            apkSize = 1L,
            body = ""
        )

    private val releases = listOf(
        release("v1.3.1", prerelease = true),
        release("v1.3.0", prerelease = true),
        release("v1.2.0"),
        release("v1.1.0"),
        release("v1.0.10")
    )

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateLogic.compareVersions("1.0.10", "1.0.9") > 0)
        assertTrue(UpdateLogic.compareVersions("v1.3.0", "1.2.9") > 0)
        assertEquals(0, UpdateLogic.compareVersions("v1.2.0", "1.2"))
    }

    @Test
    fun devBuildPrecedesItsTag() {
        assertTrue(UpdateLogic.compareVersions("1.3.1-dev.4+abc1234", "1.3.1") < 0)
        assertTrue(UpdateLogic.compareVersions("1.3.1-dev.4+abc1234", "1.3.0") > 0)
    }

    @Test
    fun stableChannelIgnoresPrereleases() {
        assertNull(UpdateLogic.selectUpdate(releases, UpdateChannel.STABLE, "1.2.0"))
        assertEquals("v1.2.0", UpdateLogic.selectUpdate(releases, UpdateChannel.STABLE, "1.1.0")?.tag)
    }

    @Test
    fun betaChannelPicksNewestRelease() {
        assertEquals("v1.3.1", UpdateLogic.selectUpdate(releases, UpdateChannel.BETA, "1.2.0")?.tag)
        assertNull(UpdateLogic.selectUpdate(releases, UpdateChannel.BETA, "1.3.1"))
    }

    @Test
    fun stableUserOnNewerBetaGetsNothing() {
        assertNull(UpdateLogic.selectUpdate(releases, UpdateChannel.STABLE, "1.3.1"))
    }

    @Test
    fun skipsDraftsAndReleasesWithoutApk() {
        val list = listOf(release("v2.0.0", draft = true), release("v1.9.0", apk = false), release("v1.5.0"))
        assertEquals("v1.5.0", UpdateLogic.selectUpdate(list, UpdateChannel.BETA, "1.3.1")?.tag)
    }

    @Test
    fun extractsChangelogBullets() {
        val body = """
            Scan the QR code.

            ## Download

            - [porkilo-v1.3.1.apk](https://example.invalid)

            ## Changelog

            - Formats: drop "items to buy" (2a85130)
            - Derive version from git (4521ba9)
        """.trimIndent()
        assertEquals(
            listOf("Formats: drop \"items to buy\"", "Derive version from git"),
            UpdateLogic.changelogLines(body)
        )
    }
}
