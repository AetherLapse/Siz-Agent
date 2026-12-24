package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChainVerificationTest {

    @Test fun rejectsSlugYoutubeUrl() {
        // paper-rings is exactly 11 chars; length alone must not pass it.
        assertNull(ChainVerification.verifiedYoutubeUrl("https://youtu.be/paper-rings", "paper rings"))
        assertNull(ChainVerification.verifiedYoutubeUrl("https://youtu.be/paper-rings"))
        assertNull(ChainVerification.verifiedYoutubeUrl("https://www.youtube.com/watch?v=paper-rings", "paper rings"))
    }

    @Test fun acceptsRealVideoId() {
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ",
            ChainVerification.verifiedYoutubeUrl("https://youtu.be/dQw4w9WgXcQ?si=abc", "paper rings"),
        )
        assertEquals(
            "https://youtu.be/abcDEF123_-",
            ChainVerification.verifiedYoutubeUrl("watch https://www.youtube.com/watch?v=abcDEF123_-&t=3"),
        )
    }

    @Test fun acceptsRealShareFormats() {
        val id = "WVkbcrOlxl8"
        for (clip in listOf(
            "https://youtu.be/$id?si=AbC123xYz",
            "youtu.be/$id?si=AbC123xYz",
            "https://www.youtube.com/watch?v=$id&si=AbC123xYz",
            "https://youtube.com/watch?si=AbC123xYz&v=$id",
            "https://m.youtube.com/watch?v=$id",
            "https://music.youtube.com/watch?v=$id&si=AbC123xYz",
            "https://www.youtube.com/shorts/$id?si=AbC123xYz",
            "https://www.youtube-nocookie.com/embed/$id",
            "Paper Rings https://youtu.be/$id?si=AbC123xYz",
        )) {
            assertEquals(clip, "https://youtu.be/$id", ChainVerification.verifiedYoutubeUrl(clip, "paper rings"))
        }
        // Slug stays rejected in every format.
        assertNull(ChainVerification.verifiedYoutubeUrl("youtu.be/paper-rings?si=AbC123xYz", "paper rings"))
    }

    @Test fun emptyClipboardIsNotSlugFailure() {
        // "Copied" snackbar + empty read = focus restriction, not a slug.
        assertTrue(ChainVerification.clipboardFailureReason(null, "youtube.com").contains("empty/unreadable"))
        assertTrue(ChainVerification.clipboardFailureReason("", "youtube.com").contains("empty/unreadable"))
        assertTrue(
            ChainVerification.clipboardFailureReason("https://youtu.be/paper-rings", "youtube")
                .contains("slug/invented"),
        )
    }

    @Test fun verifyRepeatWithoutCopyDetected() {
        val failed = listOf("verify_clipboard FAILED [clipboard read-back empty/unreadable]")
        assertTrue(ChainVerification.verifyRepeatWithoutCopy(failed))
        assertEquals(1, ChainVerification.clipboardVerifyFailures(failed))
        // A verified Copy link tap since the failure allows one more verify.
        assertFalse(
            ChainVerification.verifyRepeatWithoutCopy(
                failed + "tap Copy link [VERIFIED: tap \"Copy link\" changed the screen]",
            ),
        )
        assertFalse(ChainVerification.verifyRepeatWithoutCopy(listOf("youtube_search VERIFIED [copy]")))
    }

    @Test fun youtubeQueryFromGoalParsed() {
        assertEquals(
            "paper rings",
            ChainVerification.youtubeQueryFromGoal(
                "find paper rings on YouTube and send the link to Krishna Raj on WhatsApp",
            ),
        )
        assertNull(ChainVerification.youtubeQueryFromGoal("send the link to Krishna Raj"))
    }

    @Test fun verifySignatureCanonical() {
        // Reworded verify targets are the same step for the loop guard.
        assertEquals(
            PlannerDecision("verify_clipboard", target = "youtube.com").signature(),
            PlannerDecision("verify_clipboard", target = "youtube.com/watch").signature(),
        )
    }

    @Test fun unverifiedYoutubeTextBlocked() {
        assertTrue(ChainVerification.hasUnverifiedYoutubeUrl("https://youtu.be/paper-rings", null))
        assertTrue(
            ChainVerification.hasUnverifiedYoutubeUrl(
                "https://youtu.be/dQw4w9WgXcQ", "https://youtu.be/abcDEF123_-",
            ),
        )
        assertFalse(
            ChainVerification.hasUnverifiedYoutubeUrl(
                "https://youtu.be/dQw4w9WgXcQ", "https://youtu.be/dQw4w9WgXcQ",
            ),
        )
        assertFalse(ChainVerification.hasUnverifiedYoutubeUrl("hello", null))
    }

    @Test fun pasteMustBeReadBackFromField() {
        val link = "https://youtu.be/dQw4w9WgXcQ"
        assertFalse(ChainVerification.pasteVerified(null, link))
        assertFalse(ChainVerification.pasteVerified("", link))
        assertFalse(ChainVerification.pasteVerified("Message", link))
        assertTrue(ChainVerification.pasteVerified(link, link))
        assertTrue(ChainVerification.pasteVerified("check $link", link))
    }

    @Test fun searchResultsNeedChangeAndMarkers() {
        val before = "Package: com.google.android.googlequicksearchbox\n- paper rings"
        val after = "Package: com.google.android.googlequicksearchbox\n- paper rings\n- All\n- Images\n- Videos"
        assertTrue(ChainVerification.searchResultsVerified(before, after, "paper rings", stillEditing = false))
        assertFalse(ChainVerification.searchResultsVerified(before, after, "paper rings", stillEditing = true))
        assertFalse(ChainVerification.searchResultsVerified(before, before, "paper rings", stillEditing = false))
    }

    @Test fun doneClaimNeedsVerifiedReceipt() {
        val claim = "The Raabta YouTube link is copied and pasted into your WhatsApp chat with Krishna Raj. Review it and tap Send to deliver it."
        assertTrue(ChainVerification.unsupportedDoneClaim(claim, listOf("youtube_search VERIFIED [copy]")))
        assertFalse(
            ChainVerification.unsupportedDoneClaim(
                claim,
                listOf("youtube_search VERIFIED [copy]", "whatsapp_send VERIFIED [paste VERIFIED]"),
            ),
        )
    }
}
// Routing: plain search = quick action; additional context = planner chain.
class ChainRoutingTest {
    @org.junit.Test fun plainSearchStaysQuick() {
        org.junit.Assert.assertTrue(ChainRouting.isPlainSearch("search paper rings"))
        org.junit.Assert.assertTrue(ChainRouting.isPlainSearch("google paper rings"))
        org.junit.Assert.assertFalse(ChainRouting.hasAdditionalContext("search paper rings on youtube"))
    }

    @org.junit.Test fun additionalContextGoesToPlanner() {
        org.junit.Assert.assertTrue(ChainRouting.hasAdditionalContext("find paper rings copy link send to Krishna Raj on WhatsApp"))
        org.junit.Assert.assertTrue(ChainRouting.hasAdditionalContext("search raabta and share it"))
        org.junit.Assert.assertTrue(ChainRouting.hasAdditionalContext("google paper rings then send the link"))
        org.junit.Assert.assertFalse(ChainRouting.isPlainSearch("search paper rings copy link"))
    }
}
