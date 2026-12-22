package com.seekit.siz

internal object VoiceRequests {
    private val read = Regex("""^(?:(?:read|scan|extract|recognize)\s+(?:the\s+)?(?:text\s+(?:from|on)\s+)?(?:my |this |the )?(?:screen|page|display|screenshot|image)(?: text)?|(?:read|scan|extract|recognize) (?:the |this )?text|ocr(?: (?:my |this )?screen)?)$""", RegexOption.IGNORE_CASE)
    private val install = Regex("""^(?:install|download)\s+(.+?)(?:\s+(?:from|on)\s+(?:the\s+)?(?:google play(?: store)?|play store))?$""", RegexOption.IGNORE_CASE)

    private fun clean(raw: String) = CommandText.normalize(raw).trimEnd('.', '?', '!').replace(
        Regex("""\s+(?:for me|please)$""", RegexOption.IGNORE_CASE), "")
    fun readScreen(raw: String) = read.matches(clean(raw))
    fun installName(raw: String): String? = install.matchEntire(clean(raw))?.groupValues?.get(1)?.trim()
        ?.takeIf { it.length in 1..100 && !it.contains("://") && !it.endsWith(".apk", true) }
}
