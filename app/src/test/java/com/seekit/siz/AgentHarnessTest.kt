package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentHarnessTest {

    @Test fun contextIsBudgetedRedactedAndStructured() {
        val screen = buildString {
            appendLine("Package: com.whatsapp")
            appendLine("Focused field: hint=\"Message\" text=\"otp code 123456\"")
            appendLine("Visible labels:")
            repeat(120) { appendLine("- [tap] Control number $it with a fairly long label text") }
            appendLine("- [tap][edit][focused] Message Krishna")
        }
        val context = AgentContext.build(
            goal = "send the link to Krishna on WhatsApp",
            screen = screen,
            history = listOf(
                "youtube_search VERIFIED [clipboard read back]",
                "whatsapp_send FAILED [paste not verified]",
            ),
            session = "User: find paper rings\nSiz: copied link\nUser: call +91 98765 43210",
            persistentFacts = listOf("Krishna Raj is co-founder", "gym at 6am", "likes paper rings"),
            pendingQuestion = "\"Which language?\"",
            deviceState = "battery 49%, accessibility on",
            artifacts = mapOf("clipboard" to "https://youtu.be/abc123XYZ09", "whatsapp_contact" to "Krishna Raj"),
            workspaceFiles = listOf("wildlife-notes.md"),
            loopSummary = "turns=2 actions=1",
        )
        assertTrue(context.length <= AgentContext.MAX_CHARS + 40)
        assertFalse(context.contains("123456"))
        assertFalse(context.contains("98765"))
        assertTrue(context.contains("VERIFIED"))
        assertTrue(context.contains("FAILED"))
        assertTrue(context.contains("Krishna Raj is co-founder"))
        assertTrue(context.contains("wildlife-notes.md"))
        assertTrue(context.contains("\$clipboard (verified link)"))
        assertFalse(context.contains("abc123XYZ09"))
        assertTrue(context.contains("omitted"))
    }

    @Test fun relevantFactsRankByGoalOverlap() {
        val facts = listOf("gym at 6am", "meeting with Krishna at 7:30", "dog name is Bruno")
        val relevant = AgentContext.relevantFacts(facts, "compose mail to Krishna about meeting")
        assertEquals(listOf("meeting with Krishna at 7:30"), relevant)
        // No overlap: small recent fallback, never the whole memory.
        assertTrue(AgentContext.relevantFacts(facts, "weather today").size <= 3)
    }

    @Test fun screenBlockRanksGoalControlsFirst() {
        val snapshot = """
            Package: com.google.android.youtube
            Visible labels:
            - [tap] Home
            - Paper Rings Taylor Swift
            - [tap] Search
        """.trimIndent()
        val block = AgentContext.screenBlock(snapshot, "play paper rings")
        assertTrue(block.indexOf("Paper Rings") < block.indexOf("Home"))
        assertTrue(block.contains("Package: com.google.android.youtube"))
    }

    @Test fun loopReplansOnFailureAndStopsOnStreak() {
        val loop = AgentLoop("goal", maxActions = 12, maxReplans = 4)
        loop.onPlan(); loop.onAct("tap")
        assertEquals(LoopDirective.REPLAN,
            loop.onObserve(AgentReceipt(ReceiptStatus.FAILED, "tap", "no effect")))
        assertEquals(LoopDirective.CONTINUE,
            loop.onObserve(AgentReceipt(ReceiptStatus.VERIFIED, "tap", "screen changed")))
        assertEquals(0, loop.failureStreak)
        repeat(2) {
            assertEquals(LoopDirective.REPLAN,
                loop.onObserve(AgentReceipt(ReceiptStatus.FAILED, "tap", "no effect")))
        }
        assertEquals(LoopDirective.STOP,
            loop.onObserve(AgentReceipt(ReceiptStatus.FAILED, "tap", "no effect")))
        assertTrue(loop.progressLabel("tap").contains("Step"))
    }

    @Test fun receiptParsingClassifiesLegacyHistory() {
        assertEquals(ReceiptStatus.VERIFIED,
            AgentReceipt.parse("youtube_search VERIFIED [clipboard read back]").status)
        assertEquals(ReceiptStatus.FAILED,
            AgentReceipt.parse("whatsapp_send FAILED [paste not verified]").status)
        assertEquals(ReceiptStatus.UNVERIFIED,
            AgentReceipt.parse("Direct intent: opened [accepted; outcome unverified]").status)
        assertEquals(ReceiptStatus.BLOCKED,
            AgentReceipt.parse("Blocked unsupported done claim").status)
    }

    @Test fun jobsTrackProgress() {
        val jobs = AgentJobs()
        val job = jobs.start("j1", "Creating doc")
        jobs.update("j1", 40)
        assertTrue(job.label().contains("40%"))
        jobs.finish("j1", true, "doc.md")
        assertEquals("done", job.status)
        assertTrue(jobs.running().isEmpty())
    }

    @Test fun catalogForFiltersDetailButKeepsAllNames() {
        val catalog = DirectActionRegistry.plannerCatalogFor(
            "copy paper rings link and send to Krishna on WhatsApp", "com.whatsapp")
        assertTrue(catalog.contains("whatsapp_send"))
        assertTrue(catalog.contains("youtube_search"))
        assertTrue(catalog.contains("create_artifact"))
        assertTrue(catalog.contains("Other available actions"))
        assertTrue(catalog.length < DirectActionRegistry.plannerCatalog().length)
    }

    @Test fun workspaceSlugIsSafe() {
        assertEquals("wildlife-and-nature", SizWorkspace.slug("Wildlife & Nature!"))
        assertEquals("", SizWorkspace.slug("!!!"))
        assertTrue(SizWorkspace.slug("a".repeat(100)).length <= 48)
    }
}
