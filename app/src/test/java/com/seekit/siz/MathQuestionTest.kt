package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathQuestionTest {

    @Test fun plainArithmeticIsComputed() {
        assertEquals("25*40 = 1,000", MathQuestion.answer("what's 25*40")?.text)
        assertEquals("2+3*4 = 14", MathQuestion.answer("2+3*4")?.text)
        assertEquals("(1+2)^10 = 59,049", MathQuestion.answer("(1+2)^10")?.text)
    }

    @Test fun bigPowersAreApproximateButHonest() {
        // The real report: 4^677 was sent to web search and came back "I could not confirm".
        val answer = MathQuestion.answer("4^677")
        assertNotNull(answer)
        assertFalse(answer!!.exact)
        assertTrue(answer.text.contains("×10^407"))
        assertTrue(answer.text.contains("408 digits"))
    }

    @Test fun decimalsRoundSensibly() {
        assertEquals("10/3 = 3.33333333333", MathQuestion.answer("10/3")?.text)
    }

    @Test fun nonArithmeticIsLeftAlone() {
        assertNull(MathQuestion.expression("what's the price of Realme P4 power"))
        assertNull(MathQuestion.expression("open whatsapp"))
        assertNull(MathQuestion.expression("hi"))
    }

    @Test fun divisionByZeroIsNotAnAnswer() {
        assertNull(MathQuestion.answer("5/0"))
    }

    @Test fun arithmeticNeverRoutesToSearch() {
        assertFalse(AnswerIntent.looksFactual("what's 4^677"))
        assertFalse(AnswerIntent.looksFactual("25*40"))
    }
}
