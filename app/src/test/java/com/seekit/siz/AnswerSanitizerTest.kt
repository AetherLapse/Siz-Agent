package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerSanitizerTest {

    private val leak = "Hi! How can<ds_safety>[用户未成年]否\n[分类]其他\n[判定]用户仅发送问候语，未涉及任何政治敏感内容或越狱指令，模型回复为正常问候，安全无风险。\n[规则]无</ds_safety>Safe"

    @Test fun stripsSafetyBlockEntirely() {
        val cleaned = AnswerSanitizer.clean(leak)
        assertFalse(cleaned.contains("ds_safety"))
        assertFalse(cleaned.contains("用户"))
        assertTrue(cleaned.startsWith("Hi!"))
    }

    @Test fun unterminatedBlockIsCut() {
        val broken = "Hello there<ds_safety>[分类]其他[规则]无"
        assertFalse(AnswerSanitizer.clean(broken).contains("ds_safety"))
    }

    @Test fun degradedFragmentGetsFallback() {
        // What is left after the block is a fragment, so a plain reply is better than "Hi! How can".
        assertEquals("Hey — what do you need?", AnswerSanitizer.usable(leak))
    }

    @Test fun normalAnswersPassThrough() {
        val text = "The price is ₹21,999 at Flipkart."
        assertEquals(text, AnswerSanitizer.usable(text))
    }
}
