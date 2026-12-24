package com.seekit.siz

internal object VoiceRequests {
    // On-device OCR (LocalOcr). Broad on purpose: speech recognition mishears
    // "extract" ("rakt text from this image" reached the chat model, which
    // then wrongly claimed OCR was unavailable), so common mishearings and
    // natural phrasings route locally instead of falling through to the LLM.
    private val read = Regex(
        """^(?:(?:read|scan|extract|recognise|recognize|copy|get|grab|rakt|xtract|extracted)\s+(?:the\s+|this\s+)?(?:text\s+(?:from|on|in)\s+)?(?:my |this |the )?(?:screen|page|display|screenshot|image|photo|picture)(?: text)?|(?:read|scan|extract|copy|get|rakt) (?:the |this )?text(?: (?:from|on) (?:this|my|the) (?:screen|image|page|screenshot))?|ocr(?: (?:my |this )?(?:screen|image|page))?|what does (?:this|the screen|it) say|read this|text from (?:this|my) (?:image|screen|screenshot|page))$""",
        RegexOption.IGNORE_CASE)

    private val install = Regex("""^(?:please\s+)?(?:install|download)\s+(.+?)(?:\s+(?:from|on)\s+(?:the\s+)?(?:google play(?: store)?|play store))?$""", RegexOption.IGNORE_CASE)

    private fun clean(raw: String) = CommandText.normalize(raw).trimEnd('.', '?', '!').replace(
        Regex("""\s+(?:for me|please)$""", RegexOption.IGNORE_CASE), "")
    fun readScreen(raw: String) = read.matches(clean(raw))
    fun installName(raw: String): String? = install.matchEntire(clean(raw))?.groupValues?.get(1)?.trim()
        ?.takeIf { it.length in 1..100 && !it.contains("://") && !it.endsWith(".apk", true) }
}
