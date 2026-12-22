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
