package com.seekit.siz

/** Conservative filtering, not a guarantee that external text is non-sensitive. */
object SensitiveText {
    private val secrets = Regex("""(?i)\b(otp|one[ -]time|verification code|security code|password|passcode|authentication|bank|banking|transaction|credit card|debit card)\b|\b\d{4,8}\b""")
    fun isSensitive(text: String): Boolean = secrets.containsMatchIn(text)
}
