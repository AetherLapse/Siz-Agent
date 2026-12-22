package com.seekit.siz

import android.content.Context
import java.util.Base64

/**
 * Long-term facts the user explicitly asks Siz to remember ("remember that my
 * gym is at 6am"), persisted across sessions/service restarts in private
 * SharedPreferences. Only explicit remember commands are stored — Siz never
 * silently mines conversations for facts. Facts are injected into chat,
 * answer and planner prompts so later sessions can use them, and the user can
 * list ("what do you remember"), remove ("forget ...") or wipe them, or turn
 * the whole feature off in Siz Settings.
 */
internal object PersistentMemoryLogic {
    const val MAX_FACTS = 50
    const val MAX_FACT_CHARS = 240

    sealed interface Command {
        data class Remember(val fact: String) : Command
        data class Forget(val query: String) : Command
        data object ForgetAll : Command
        data object List : Command
    }

    private val remember = Regex(
        """^(?:please\s+)?remember\s+(?:that\s+|this[:\s]+)?(.+)$""", RegexOption.IGNORE_CASE)
    private val forget = Regex(
        """^(?:please\s+)?forget\s+(?:that\s+|about\s+)?(.+)$""", RegexOption.IGNORE_CASE)
    private val list = Regex(
        """^(?:what\s+do\s+you\s+remember(?:\s+about\s+me)?|list\s+(?:your\s+)?memories|show\s+(?:your\s+)?memories)$""",
        RegexOption.IGNORE_CASE)

    fun parse(raw: String): Command? {
        val text = CommandText.normalize(raw).trim().trimEnd('.', '?', '!')
        if (list.matches(text)) return Command.List
        remember.matchEntire(text)?.groupValues?.get(1)?.trim()?.let { fact ->
            // "remember to send X" is a reminder/task, not a fact to store.
            if (fact.startsWith("to ", ignoreCase = true)) return null
            return fact.takeIf { it.length in 3..MAX_FACT_CHARS }?.let { Command.Remember(it) }
        }
        forget.matchEntire(text)?.groupValues?.get(1)?.trim()?.let { query ->
            if (query.equals("everything", true) || query.equals("all", true) ||
                query.equals("all memories", true) || query.equals("my memories", true)) {
                return Command.ForgetAll
            }
            return query.takeIf { it.isNotBlank() }?.let { Command.Forget(it) }
        }
        return null
    }

    /** Adds [fact], de-duplicated case-insensitively; newest wins, oldest drops past the cap. */
    fun add(facts: List<String>, fact: String): List<String> =
        (facts.filterNot { it.equals(fact, ignoreCase = true) } + fact).takeLast(MAX_FACTS)

    /** Removes facts containing every significant word of [query]. Returns kept to removed-count. */
    fun remove(facts: List<String>, query: String): Pair<List<String>, Int> {
        val words = query.lowercase().split(Regex("""[^a-z0-9]+""")).filter { it.length > 2 }
        if (words.isEmpty()) return facts to 0
        val kept = facts.filterNot { fact -> words.all { fact.lowercase().contains(it) } }
        return kept to (facts.size - kept.size)
    }

    fun encode(facts: List<String>): String = facts.joinToString("\n") {
        Base64.getEncoder().encodeToString(it.toByteArray(Charsets.UTF_8))
    }

    fun decode(raw: String?): List<String> = raw.orEmpty().lines().mapNotNull { line ->
        runCatching { String(Base64.getDecoder().decode(line.trim()), Charsets.UTF_8) }
            .getOrNull()?.takeIf { it.isNotBlank() }
    }.takeLast(MAX_FACTS)

    /** Prompt block, empty when there is nothing to inject. */
    fun promptBlock(facts: List<String>): String =
        if (facts.isEmpty()) "" else
            "\n\nUSER MEMORY (facts the user explicitly asked you to remember; use them when relevant, " +
                "never invent more):\n" + facts.joinToString("\n") { "- $it" }
}

internal class PersistentMemoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("siz_memory", Context.MODE_PRIVATE)
    private val settings = context.getSharedPreferences("siz", Context.MODE_PRIVATE)

    val enabled: Boolean get() = settings.getBoolean(SizSettings.PERSISTENT_MEMORY, true)

    fun facts(): List<String> = PersistentMemoryLogic.decode(prefs.getString(KEY, null))

    fun promptBlock(): String = if (enabled) PersistentMemoryLogic.promptBlock(facts()) else ""

    /** Facts relevant to [query] only — token budget + privacy over dumping all memory. */
    fun relevantFacts(query: String): List<String> =
        if (enabled) AgentContext.relevantFacts(facts(), query) else emptyList()

    fun promptBlockFor(query: String): String =
        if (enabled) PersistentMemoryLogic.promptBlock(relevantFacts(query)) else ""

    /** Executes a memory command and returns the user-facing reply. */
    fun execute(command: PersistentMemoryLogic.Command): String {
        if (!enabled && command is PersistentMemoryLogic.Command.Remember) {
            return "Persistent memory is off in Siz Settings, so I didn't store that."
        }
        return when (command) {
            is PersistentMemoryLogic.Command.Remember -> {
                prefs.edit().putString(KEY, PersistentMemoryLogic.encode(
                    PersistentMemoryLogic.add(facts(), command.fact))).apply()
                "Remembered: ${command.fact}"
            }
            is PersistentMemoryLogic.Command.Forget -> {
                val (kept, removed) = PersistentMemoryLogic.remove(facts(), command.query)
                if (removed == 0) "I don't have a memory matching “${command.query}”."
                else {
                    prefs.edit().putString(KEY, PersistentMemoryLogic.encode(kept)).apply()
                    "Forgot $removed ${if (removed == 1) "memory" else "memories"}."
                }
            }
            PersistentMemoryLogic.Command.ForgetAll -> {
                prefs.edit().remove(KEY).apply()
                "All memories cleared."
            }
            PersistentMemoryLogic.Command.List -> facts().let {
                if (it.isEmpty()) "I don't remember anything yet. Say “remember that …” and I'll keep it across sessions."
                else "Here's what I remember:\n" + it.joinToString("\n") { fact -> "• $fact" }
            }
        }
    }

    fun clear() = prefs.edit().remove(KEY).apply()

    private companion object { const val KEY = "facts" }
}
