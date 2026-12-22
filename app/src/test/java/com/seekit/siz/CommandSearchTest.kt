package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandSearchTest {
    @Test fun matchesWordsAcrossCategoryAndExampleInAnyOrder() {
        assertEquals(listOf("apps.install"), SkillCatalog.search("  TELEGRAM   apps install ").map { it.id })
        assertTrue(SkillCatalog.search("timer").any { it.id == "time.timer" })
    }

    @Test fun requiresEveryWord() {
        assertTrue(SkillCatalog.search("timer nonexistent").isEmpty())
    }
}
