package com.seekit.siz

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SizDiagnosticsTest {
    @Test fun redactsCommonCredentialShapes() {
        val source = "Bearer abcdefghijklmnopqrstuvwxyz AIzaABCDEFGHIJKLMNOPQRSTUV key-abcdefghijklmnop"
        val sanitized = DiagnosticSanitizer.sanitize(source)

        assertFalse(sanitized.contains("abcdefghijklmnopqrstuvwxyz"))
        assertFalse(sanitized.contains("AIzaABCDEFGHIJKLMNOPQRSTUV"))
        assertFalse(sanitized.contains("key-abcdefghijklmnop"))
        assertTrue(sanitized.contains("redacted"))
    }

    @Test fun preservesOrdinaryDiagnosticText() {
        val source = "Planner chose tap target=Despacito"
        assertTrue(DiagnosticSanitizer.sanitize(source).contains("Despacito"))
    }
}
