package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityCatalogTest {

    @Test fun blockFitsTokenBudget() {
        val block = CapabilityCatalog.block()
        assertTrue("block is ${block.length} chars", block.length <= CapabilityCatalog.MAX_CHARS)
        // ~4 chars/token: the cap is the ~400-token budget from the plan.
        assertTrue(block.length / 4 <= 400)
    }

    @Test fun blockListsEveryPlannerAction() {
        val block = CapabilityCatalog.block()
        for (action in PlannerClient.ALLOWED_ACTIONS) {
            assertTrue("missing action $action in:\n$block", block.contains(action))
        }
        // Semantics may only describe real actions, never invent one.
        assertTrue(PlannerClient.ALLOWED_ACTIONS.containsAll(CapabilityCatalog.semantics.keys))
    }

    @Test fun blockCountsComeFromCode() {
        val block = CapabilityCatalog.block()
        assertTrue(block.contains("${ActionAliases.entries.size} alias actions"))
        assertTrue(block.contains("${SkillCatalog.all.size} skill recipes"))
        assertTrue(block.contains("${AppIntentRegistry.profiles.size} known apps"))
        for (category in SkillCatalog.all.map { it.category }.toSet()) {
            assertTrue("missing category $category", block.contains(category))
        }
    }

    @Test fun blockStatesHardLimitsTruthfully() {
        val block = CapabilityCatalog.block().lowercase()
        assertTrue(block.contains("no background execution"))
        assertTrue(block.contains("never claim sent/saved"))
        assertTrue(block.contains("calendar create-only"))
        assertTrue(block.contains("no live weather/location yet"))
    }

    @Test fun chatPromptForbidsSearchFramingAndCarriesCapabilities() {
        val prompt = CapabilityCatalog.chatSystemPrompt()
        assertTrue(prompt.contains("never mention search"))
        assertTrue(prompt.contains(CapabilityCatalog.block()))
        assertEquals(prompt, CapabilityCatalog.chatSystemPrompt())
    }
}
