package com.seekit.siz

import java.util.UUID

object ChatThreads {
    const val THREAD_LIMIT = 50
    const val MESSAGE_LIMIT = 300
    const val NEW_CHAT = "New chat"
    private const val CONTEXT_EXCHANGES = 4

    enum class Role(val promptLabel: String) {
        USER("User"), ANSWER("Siz"), ACTION("Action outcome"), ERROR("Error")
    }

    data class Message(val role: Role, val text: String, val at: Long)

    data class Thread(
        val id: String,
        val updatedAt: Long,
        val firstUserTitle: String? = null,
        val messages: List<Message> = emptyList(),
    ) {
        val title: String get() = firstUserTitle ?: NEW_CHAT
    }

    fun create(now: Long): Thread = Thread(UUID.randomUUID().toString(), now)

    fun append(thread: Thread, message: Message): Thread = thread.copy(
        updatedAt = maxOf(thread.updatedAt, message.at),
        firstUserTitle = thread.firstUserTitle ?: if (message.role == Role.USER) {
            oneLine(message.text, 40).ifBlank { NEW_CHAT }
        } else null,
        messages = (thread.messages + message).takeLast(MESSAGE_LIMIT),
    )

    fun preview(thread: Thread): String =
        oneLine(thread.messages.lastOrNull()?.text.orEmpty(), 100).ifBlank { "No messages yet" }

    fun newestFirst(threads: Iterable<Thread>): List<Thread> =
        threads.sortedWith(compareByDescending<Thread> { it.updatedAt }.thenBy { it.id })

    fun prune(threads: Iterable<Thread>): List<Thread> = newestFirst(threads).take(THREAD_LIMIT)

    fun context(thread: Thread, exchanges: Int = CONTEXT_EXCHANGES): String {
        if (exchanges <= 0) return ""
        val first = thread.messages.indices.reversed().asSequence()
            .filter { thread.messages[it].role == Role.USER }
            .take(exchanges)
            .lastOrNull() ?: return ""
        return thread.messages.subList(first, thread.messages.size).joinToString("\n") {
            "${it.role.promptLabel}: ${oneLine(it.text, 500)}"
        }
    }

    /** Resolves a search against recent questions in the same saved chat, including earlier follow-ups. */
    fun searchQuery(thread: Thread, question: String, now: Long): String? {
        val memory = ConversationMemory(windowMs = Long.MAX_VALUE)
        val previous = thread.messages.asReversed().asSequence()
            .filter { it.role == Role.USER }
            .take(CONTEXT_EXCHANGES)
            .toList()
            .asReversed()
        for (message in previous) {
            val subject = when {
                memory.expand(message.text, message.at) != message.text.trim() -> memory.lastSubject(message.at)
                AnswerIntent.looksFactual(message.text) -> QuestionSubject.of(message.text)
                else -> null
            }
            memory.record(message.text, subject, "", message.at)
        }
        val expanded = memory.expand(question, now)
        return expanded.takeIf { it != question.trim() || AnswerIntent.looksFactual(it) }
    }

    /** Plain-text export of whole threads, oldest message first within each thread. */
    fun export(threads: List<Thread>, formatTime: (Long) -> String): String =
        threads.joinToString("\n\n---\n\n") { thread ->
            buildString {
                appendLine(thread.title)
                thread.messages.forEach { message ->
                    val who = when (message.role) {
                        Role.USER -> "You"
                        Role.ANSWER -> "Siz"
                        Role.ACTION -> "Action"
                        Role.ERROR -> "Error"
                    }
                    appendLine("[${formatTime(message.at)}] $who: ${message.text}")
                }
            }.trimEnd()
        }

    private val whitespace = Regex("""\s+""")

    private fun oneLine(text: String, limit: Int): String {
        val line = text.replace(whitespace, " ").trim()
        val count = line.codePointCount(0, line.length)
        return if (count <= limit) line else line.substring(0, line.offsetByCodePoints(0, limit - 1)).trimEnd() + "…"
    }
}
