package com.example

import com.example.core.java.HashtagSanitizer
import com.example.core.java.YouTubeQuotaCalculator
import com.example.core.network.InMemoryTokenBundle
import com.example.data.model.PermissionStatus
import com.example.data.model.VideoPipelineItem
import com.example.data.model.VideoPipelineStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelsFlowLogicTest {

    @Test
    fun canPublish_blocksUnverifiedOrFlaggedItems() {
        val unverified = VideoPipelineItem(
            ownershipConfirmed = false,
            hasThirdPartyMusic = false,
            hasThirdPartyFootage = false,
            permissionStatus = PermissionStatus.UNVERIFIED.name,
            status = VideoPipelineStatus.ANALYZED.name
        )
        assertFalse(unverified.canPublish)

        val copyrightedMusic = VideoPipelineItem(
            ownershipConfirmed = true,
            hasThirdPartyMusic = true,
            hasThirdPartyFootage = false,
            permissionStatus = PermissionStatus.OWNED_CONFIRMED.name,
            status = VideoPipelineStatus.APPROVED.name
        )
        assertFalse(copyrightedMusic.canPublish)

        val copyrightedFootage = VideoPipelineItem(
            ownershipConfirmed = true,
            hasThirdPartyMusic = false,
            hasThirdPartyFootage = true,
            permissionStatus = PermissionStatus.OWNED_CONFIRMED.name,
            status = VideoPipelineStatus.APPROVED.name
        )
        assertFalse(copyrightedFootage.canPublish)

        val alreadyUploaded = VideoPipelineItem(
            ownershipConfirmed = true,
            hasThirdPartyMusic = false,
            hasThirdPartyFootage = false,
            permissionStatus = PermissionStatus.OWNED_CONFIRMED.name,
            status = VideoPipelineStatus.UPLOADED.name
        )
        assertFalse(alreadyUploaded.canPublish)

        val blocked = VideoPipelineItem(
            ownershipConfirmed = true,
            hasThirdPartyMusic = false,
            hasThirdPartyFootage = false,
            permissionStatus = PermissionStatus.RESTRICTED_BLOCKED.name,
            status = VideoPipelineStatus.BLOCKED.name
        )
        assertFalse(blocked.canPublish)
    }

    @Test
    fun canPublish_allowsOwnedAndCleanItem() {
        val owned = VideoPipelineItem(
            ownershipConfirmed = true,
            hasThirdPartyMusic = false,
            hasThirdPartyFootage = false,
            permissionStatus = PermissionStatus.OWNED_CONFIRMED.name,
            status = VideoPipelineStatus.APPROVED.name
        )
        assertTrue(owned.canPublish)
    }

    @Test
    fun tokenExpiry_appliesSafetySkewWindow() {
        val now = System.currentTimeMillis()
        val expiringSoon = InMemoryTokenBundle(accessToken = "tok", expiresAtEpochMs = now + 30_000L)
        assertTrue(expiringSoon.isExpired)

        val valid = InMemoryTokenBundle(accessToken = "tok", expiresAtEpochMs = now + 5 * 60_000L)
        assertFalse(valid.isExpired)
    }

    @Test
    fun hashtagSanitizer_includesShortsAndDeduplicates() {
        val out = HashtagSanitizer.sanitizeHashtags("shorts, #Tech; tech, AI")
        assertTrue(out.startsWith("#Shorts"))
        assertEquals(3, out.split(" ").size)
    }

    @Test
    fun titleSanitizer_stripsNewlinesAndCapsLength() {
        val longTitle = "A\nB\t" + "x".repeat(120)
        val out = HashtagSanitizer.sanitizeTitle(longTitle)
        assertFalse(out.contains("\n"))
        assertFalse(out.contains("\t"))
        assertTrue(out.length <= HashtagSanitizer.MAX_YOUTUBE_TITLE_LENGTH)
    }

    @Test
    fun quotaCalculator_computesRemainingUploads() {
        assertEquals(6, YouTubeQuotaCalculator.estimateRemainingUploads(0))
        assertEquals(5, YouTubeQuotaCalculator.estimateRemainingUploads(YouTubeQuotaCalculator.COST_VIDEO_UPLOAD))
        assertEquals(0, YouTubeQuotaCalculator.estimateRemainingUploads(10_500))
    }
}
