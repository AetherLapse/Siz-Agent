package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionPolicyTest {
    @Test fun repeatedActionReplansBeforeStopping() {
        val guard = PlannerLoopGuard(allowedReplans = 2)
        val screen = "Package: com.google.android.youtube\nVisible labels:\n- Despacito"

        assertEquals(RepeatActionDecision.EXECUTE, guard.evaluate("play_media:despacito:youtube", screen))
        assertEquals(RepeatActionDecision.REPLAN, guard.evaluate("play_media:despacito:youtube", screen))
        assertEquals(RepeatActionDecision.REPLAN, guard.evaluate("play_media:despacito:youtube", screen))
        assertEquals(RepeatActionDecision.STOP, guard.evaluate("play_media:despacito:youtube", screen))
    }

    @Test fun screenChangeMakesTheActionEligibleAgain() {
        val guard = PlannerLoopGuard()
        val signature = "tap:despacito::"

        assertEquals(RepeatActionDecision.EXECUTE, guard.evaluate(signature, "Package: youtube\n- Results"))
        assertEquals(RepeatActionDecision.EXECUTE, guard.evaluate(signature, "Package: youtube\n- Video player"))
    }

    @Test fun screenFingerprintIgnoresLabelOrdering() {
        val first = "Package: app\n- Search\n- Result"
        val reordered = "- Result\nPackage: app\n- Search"
        assertEquals(PlannerLoopGuard.screenFingerprint(first), PlannerLoopGuard.screenFingerprint(reordered))
    }

    @Test fun recognisesPlaybackEvidenceWithoutTreatingPlayAsProof() {
        assertTrue(MediaUiHeuristics.hasPlaybackEvidence("Package: youtube\n- Pause video"))
        assertFalse(MediaUiHeuristics.hasPlaybackEvidence("Package: youtube\n- Video player"))
        assertFalse(MediaUiHeuristics.hasPlaybackEvidence("Package: youtube\n- Now playing"))
        assertTrue(MediaUiHeuristics.hasPlaybackEvidence("Package: spotify\n- [tap] Pause"))
        assertFalse(MediaUiHeuristics.hasPlaybackEvidence("Package: youtube\n- Play Despacito"))
        val youtube = AppIntentRegistry.find("youtube")
        assertTrue(MediaUiHeuristics.hasProviderPlaybackEvidence("Package: com.google.android.youtube\n- [tap] Pause", youtube))
        assertFalse(MediaUiHeuristics.hasProviderPlaybackEvidence("Package: com.spotify.music\n- [tap] Pause", youtube))
    }

    @Test fun recognisesPlannerInternalLoopRefusal() {
        assertTrue(MediaUiHeuristics.isInternalLoopRefusal("I can't do the same action twice"))
        assertTrue(MediaUiHeuristics.isInternalLoopRefusal("I can’t do the same action twice"))
        assertFalse(MediaUiHeuristics.isInternalLoopRefusal("Please choose one of the two videos"))
    }

    @Test fun genericControlWordsExcludeEditableFields() {
        assertTrue(TapTargetPolicy.excludeEditableFor("search"))
        assertTrue(TapTargetPolicy.excludeEditableFor(" Send "))
        assertTrue(TapTargetPolicy.excludeEditableFor("submit"))
        assertFalse(TapTargetPolicy.excludeEditableFor("paper rings"))
        assertFalse(TapTargetPolicy.excludeEditableFor("search results"))
    }

    @Test fun searchTapNeverActivatesTheSearchFieldItself() {
        // The reported bug: "search" matched the editable field (hint/view id)
        // and tapping it cleared the query the planner had just typed.
        assertTrue(TapTargetPolicy.shouldExclude(
            "search", listOf("Search YouTube", "search"), nodeEditable = true,
            actionNodeEditable = true, excludeEditable = true,
        ))
        assertTrue(TapTargetPolicy.shouldExclude(
            "send", listOf("Message"), nodeEditable = false,
            actionNodeEditable = true, excludeEditable = true,
        ))
        // A real non-editable search button is still allowed.
        assertFalse(TapTargetPolicy.shouldExclude(
            "search", listOf("Search"), nodeEditable = false,
            actionNodeEditable = false, excludeEditable = true,
        ))
        // Non-generic taps may still focus an editable field by its label.
        assertFalse(TapTargetPolicy.shouldExclude(
            "message", listOf("Message"), nodeEditable = true,
            actionNodeEditable = true, excludeEditable = false,
        ))
    }

    @Test fun clearQueryButtonIsNeverASubmitSubstitute() {
        for (label in listOf("Clear search query", "clear_search", "✕", "Clear text")) {
            assertTrue(label, TapTargetPolicy.isClearQueryLabel(label))
            assertTrue(label, TapTargetPolicy.shouldExclude(
                "search", listOf(label), nodeEditable = false,
                actionNodeEditable = false, excludeEditable = true,
            ))
        }
        // An explicit clear request may still tap it.
        assertFalse(TapTargetPolicy.shouldExclude(
            "clear search query", listOf("Clear search query"), nodeEditable = false,
            actionNodeEditable = false, excludeEditable = false,
        ))
        assertFalse(TapTargetPolicy.isClearQueryLabel("Search"))
        assertFalse(TapTargetPolicy.isClearQueryLabel("Clear skies ahead"))
    }

    @Test fun submitFallbackExcludesHintAndCurrentFieldText() {
        val exclude = setOf("search youtube", "paper rings")
        assertTrue(TapTargetPolicy.shouldExclude(
            "search", listOf("Search YouTube"), nodeEditable = false,
            actionNodeEditable = false, excludeEditable = true, excludeLabels = exclude,
        ))
        assertTrue(TapTargetPolicy.shouldExclude(
            "search", listOf("paper rings"), nodeEditable = false,
            actionNodeEditable = false, excludeEditable = true, excludeLabels = exclude,
        ))
        assertFalse(TapTargetPolicy.shouldExclude(
            "search", listOf("Search"), nodeEditable = false,
            actionNodeEditable = false, excludeEditable = true, excludeLabels = exclude,
        ))
    }

    @Test fun submitFallbackRequiresExactGenericLabel() {
        assertTrue(TapTargetPolicy.isExactGenericLabel("search", "Search"))
        assertTrue(TapTargetPolicy.isExactGenericLabel("send", "Send message"))
        assertFalse(TapTargetPolicy.isExactGenericLabel("go", "Google"))
        assertFalse(TapTargetPolicy.isExactGenericLabel("search", "Search YouTube"))
        assertFalse(TapTargetPolicy.isExactGenericLabel("send", "Sending"))
    }

    @Test fun typedTextLandingIsVerifiedAgainstFieldText() {
        assertTrue(TapTargetPolicy.typedTextLanded("paper rings", "paper rings"))
        assertTrue(TapTargetPolicy.typedTextLanded("paper rings", "Paper Rings"))
        assertTrue(TapTargetPolicy.typedTextLanded("paper rings", "paper rings taylor swift"))
        assertFalse(TapTargetPolicy.typedTextLanded("paper rings", ""))
        assertFalse(TapTargetPolicy.typedTextLanded("paper rings", null))
        assertFalse(TapTargetPolicy.typedTextLanded("paper rings", "Search YouTube", hint = "Search YouTube"))
        assertFalse(TapTargetPolicy.typedTextLanded("paper rings", "despacito"))
        assertTrue(TapTargetPolicy.typedTextLanded("", ""))
        assertTrue(TapTargetPolicy.typedTextLanded("", "Search", hint = "Search"))
        assertTrue(TapTargetPolicy.typedTextLanded("9876543210", "98765 43210"))
        assertFalse(TapTargetPolicy.typedTextLanded("a", "search"))
    }

    @Test fun typeReceiptVerifiesFieldContainsText() {
        val before = "Package: com.google.android.youtube\nVisible labels:\n- [tap] Search"
        val after = "Package: com.google.android.youtube\nVisible labels:\n- paper rings\n- [tap] Clear search query"
        val verified = ActionReceipts.receipt(VoiceCommand.TypeText("paper rings"), before, after, "paper rings")
        assertTrue(verified, verified.startsWith("VERIFIED:"))
        assertTrue(verified, "do not type it again" in verified)
        val failed = ActionReceipts.receipt(VoiceCommand.TypeText("paper rings"), before, before, "")
        assertTrue(failed, failed.startsWith("FAILED:"))
        assertTrue(failed, "do not submit yet" in failed)
    }

    @Test fun submitReceiptDistinguishesResultsFromNoEffect() {
        val before = "Package: com.google.android.youtube\nVisible labels:\n- paper rings\n- [tap] Clear search query"
        val results = "Package: com.google.android.youtube\nVisible labels:\n- Paper Rings Taylor Swift\n- [tap] Filters"
        val verified = ActionReceipts.receipt(VoiceCommand.Submit, before, results)
        assertTrue(verified, verified.startsWith("VERIFIED:"))
        assertTrue(verified, "do not tap search/send again" in verified)
        val failed = ActionReceipts.receipt(VoiceCommand.Submit, before, before)
        assertTrue(failed, failed.startsWith("FAILED:"))
        assertTrue(failed, "clear button" in failed)
    }

    @Test fun tapReceiptSummarisesLabelDiff() {
        val before = "Package: app\nVisible labels:\n- [tap] Settings\n- Home"
        val after = "Package: app\nVisible labels:\n- [tap] Wi-Fi\n- Home"
        val verified = ActionReceipts.receipt(VoiceCommand.Tap("Settings"), before, after)
        assertTrue(verified, verified.startsWith("VERIFIED:"))
        assertTrue(verified, "Wi-Fi" in verified && "Settings" in verified)
        val failed = ActionReceipts.receipt(VoiceCommand.Tap("Settings"), before, before)
        assertTrue(failed, failed.startsWith("FAILED:"))
    }

    @Test fun receiptLabelAndPackageParsing() {
        val snapshot = "Package: com.whatsapp\nVisible labels:\n- [tap] Send\n- Message\n"
        assertEquals("com.whatsapp", ActionReceipts.packageOf(snapshot))
        assertEquals(setOf("Send", "Message"), ActionReceipts.labels(snapshot))
    }
}
