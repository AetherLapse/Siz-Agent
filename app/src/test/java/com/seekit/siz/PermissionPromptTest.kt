package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionPromptTest {
    @Test fun existingGrantNeedsNoPrompt() {
        assertEquals(PermissionPrompt.GRANTED, PermissionPrompt.decide(emptyList(), { true }, { false }))
    }

    @Test fun firstRequestDoesNotRequireRationale() {
        assertEquals(PermissionPrompt.REQUEST, PermissionPrompt.decide(listOf("mic"), { false }, { false }))
    }

    @Test fun temporaryDenialCanBeRetried() {
        assertEquals(PermissionPrompt.REQUEST, PermissionPrompt.decide(listOf("mic"), { true }, { true }))
    }

    @Test fun blockedPermissionInGroupRequiresSettings() {
        assertEquals(PermissionPrompt.SETTINGS,
            PermissionPrompt.decide(listOf("contacts", "calls"), { true }, { it == "contacts" }))
    }
}
