package com.seekit.siz

/** Generic list-card model rendered by [SizOverlayView.showListCard]. Pure Kotlin: unit-tested. */
internal sealed interface SizRowAction {
    data object None : SizRowAction
    /** Routes through the existing verified PlayMedia flow (DirectCommandParser -> executeDirectGoal). */
    data class Play(val query: String, val app: String? = null) : SizRowAction
    data class OpenCalendarEvent(val eventId: Long, val beginMs: Long) : SizRowAction
    data class OpenUrl(val url: String) : SizRowAction
    data object OpenAppSettings : SizRowAction
}

internal data class SizListRow(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val actionLabel: String? = null,
    val action: SizRowAction = SizRowAction.None,
)

internal data class SizListCard(
    val title: String,
    val headline: String = "",
    val rows: List<SizListRow> = emptyList(),
    val emptyText: String = "",
    val footer: String = "",
) {
    /** Plain-text form for chat history, copy/share, TTS and the lockscreen mirror. */
    fun summary(): String = buildString {
        append(title)
        if (headline.isNotBlank()) append(" · ").append(headline)
        if (rows.isEmpty() && emptyText.isNotBlank()) append('\n').append(emptyText)
        rows.forEach { row ->
            append('\n').append("· ").append(row.title)
            if (row.subtitle.isNotBlank()) append(" — ").append(row.subtitle)
        }
        if (footer.isNotBlank()) append('\n').append(footer)
    }
}

/** The user's own command, shown as a small top-right bubble above progress and final cards. */
internal object CommandBubble {
    const val MAX_CHARS = 90

    fun display(command: String, expanded: Boolean): String {
        val clean = command.trim().replace(Regex("\\s+"), " ")
        if (expanded || clean.length <= MAX_CHARS) return clean
        return clean.take(MAX_CHARS - 1).trimEnd() + "…"
    }

    fun isTruncatable(command: String): Boolean =
        command.trim().replace(Regex("\\s+"), " ").length > MAX_CHARS
}
