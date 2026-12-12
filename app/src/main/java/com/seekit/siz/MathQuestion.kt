package com.seekit.siz

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

/**
 * Arithmetic the phone can do itself.
 *
 * "what's 4^677" used to fall through to web search, which answered "I could not confirm" — a calculator page
 * cannot contain a 408-digit number, and the model was told not to invent one. Siz should simply compute it.
 *
 * Only plain arithmetic is handled: integers, decimals, parentheses, `+ - * / % ^`. Anything else returns null and
 * the question routes as usual.
 */
object MathQuestion {

    private val triggers = Regex(
        """^(what('| i)?s|what is|how much is|calculate|compute|evaluate|solve|tell me)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val allowed = Regex("""^[0-9+\-*/^%()., ]+$""")
    private val hasOperator = Regex("""[+\-*/^%]""")
    private val exactLimit = 44

    data class Answer(val text: String, val exact: Boolean)

    /** Strips the question framing and returns the bare expression, or null when this is not arithmetic. */
    fun expression(raw: String): String? {
        var text = raw.trim().trimEnd('?', '!', '.').trim()
        if (text.isEmpty()) return null
        text = text.replace(triggers, "").trim()
        text = text.replace(Regex("""\s*=\s*$"""), "").trim()
        if (text.length !in 3..60) return null
        if (!allowed.matches(text)) return null
        if (!hasOperator.containsMatchIn(text)) return null
        if (!text.any { it.isDigit() }) return null
        return text
    }

    /** Computes the expression. Returns null when it is not arithmetic or cannot be evaluated. */
    fun answer(raw: String): Answer? {
        val expr = expression(raw) ?: return null
        val value = runCatching { evaluate(expr) }.getOrNull() ?: return null

        val plain = value.stripTrailingZeros()
        if (plain.scale() <= 0) {
            val digits = plain.toBigInteger().abs().toString()
            if (digits.length <= exactLimit) {
                return Answer("${pretty(expr)} = ${grouped(digits)}", exact = true)
            }
            return Answer("${pretty(expr)} = ${scientific(plain.toBigInteger())} — ${digits.length} digits, too long to show in full", exact = false)
        }
        val rounded = plain.round(MathContext(12, RoundingMode.HALF_UP)).toPlainString()
        return Answer("${pretty(expr)} = $rounded", exact = true)
    }

    private fun pretty(expr: String) = expr.replace(Regex("""\s+"""), " ").trim()

    private fun grouped(digits: String): String =
        digits.reversed().chunked(3).joinToString(",").reversed()

    private fun scientific(value: BigInteger): String {
        val digits = value.abs().toString()
        val mantissa = "${digits[0]}.${digits.drop(1).take(4)}".trimEnd('.')
        return "$mantissa×10^${digits.length - 1}"
    }

    // --- evaluator: recursive descent over BigDecimal, ^ requires whole exponents ---

    private fun evaluate(input: String): BigDecimal {
        val parser = Parser(input.replace(",", "").replace(" ", ""))
        val value = parser.expression()
        require(parser.atEnd()) { "trailing input" }
        return value
    }

    private class Parser(private val text: String) {
        private var index = 0

        fun atEnd() = index >= text.length

        fun expression(): BigDecimal {
            var value = term()
            while (true) {
                when (peek()) {
                    '+' -> { index++; value = value.add(term()) }
                    '-' -> { index++; value = value.subtract(term()) }
                    else -> return value
                }
            }
        }

        private fun term(): BigDecimal {
            var value = power()
            while (true) {
                when (peek()) {
                    '*' -> { index++; value = value.multiply(power()) }
                    '/' -> {
                        index++
                        val divisor = power()
                        require(divisor.signum() != 0) { "division by zero" }
                        value = value.divide(divisor, MathContext(34, RoundingMode.HALF_UP))
                    }
                    '%' -> {
                        index++
                        val divisor = power()
                        require(divisor.signum() != 0) { "division by zero" }
                        value = value.remainder(divisor)
                    }
                    else -> return value
                }
            }
        }

        private fun power(): BigDecimal {
            val base = unary()
            if (peek() == '^') {
                index++
                val exponent = power()
                return pow(base, exponent)
            }
            return base
        }

        private fun unary(): BigDecimal {
            val c = peek()
            if (c == '-') { index++; return unary().negate() }
            if (c == '+') { index++; return unary() }
            return atom()
        }

        private fun atom(): BigDecimal {
            if (peek() == '(') {
                index++
                val value = expression()
                require(peek() == ')') { "missing )" }
                index++
                return value
            }
            val start = index
            while (!atEnd() && (text[index].isDigit() || text[index] == '.')) index++
            require(index > start) { "number expected at $start" }
            return BigDecimal(text.substring(start, index))
        }

        private fun peek(): Char? = if (atEnd()) null else text[index]
    }

    private fun pow(base: BigDecimal, exponent: BigDecimal): BigDecimal {
        val whole = exponent.stripTrailingZeros()
        require(whole.scale() <= 0) { "fractional exponent" }
        val power = whole.toInt()
        require(power in 0..100_000) { "exponent out of range" }
        if (base.scale() <= 0) {
            return BigDecimal(base.toBigInteger().pow(power))
        }
        return base.pow(power)
    }
}
