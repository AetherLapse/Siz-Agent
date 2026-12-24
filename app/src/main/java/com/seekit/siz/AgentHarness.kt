package com.seekit.siz

/**
 * Harness core for Siz: the same plan -> act -> observe -> verify -> replan
 * loop a server agent runs, adapted to a phone. Pure Kotlin (no android.*)
 * so it is unit-testable; Android executors live in SizVoiceService and
 * report back as [AgentReceipt]s.
 *
 * Why this exists: the planner used to receive a raw label dump, an
 * unstructured history list and the whole capability/memory text every turn.
 * That is why the model acted "dumber" on-device than in a harness — poor
 * context, not a poor model. [AgentContext] assembles a budgeted,
 * relevance-ranked, redacted observation; [AgentLoop] tracks phase,
 * receipts and replan budget so progress shown to the user and receipts fed
 * to the model always agree.
 */

enum class AgentPhase { PLAN, ACT, OBSERVE, VERIFY, REPLAN, ASK, DONE, FAILED }

enum class ReceiptStatus { VERIFIED, FAILED, UNVERIFIED, BLOCKED, INFO }

/** One structured postcondition receipt: what was attempted and what was proven. */
data class AgentReceipt(
    val status: ReceiptStatus,
    val action: String,
    val detail: String,
    val nextHint: String = "",
) {
    fun render(): String = buildString {
        append(status.name).append(' ').append(action)
        if (detail.isNotBlank()) append(" [").append(detail).append(']')
        if (nextHint.isNotBlank()) append(" -> ").append(nextHint)
    }

    companion object {
        /** Parses legacy free-text history lines into structured receipts. */
        fun parse(line: String): AgentReceipt {
            val text = line.trim()
            val status = when {
                text.contains("VERIFIED", true) && !text.contains("UNVERIFIED", true) &&
                    !text.contains("not verified", true) && !text.contains("isn't verified", true) ->
                    ReceiptStatus.VERIFIED
                text.contains("FAILED", true) || text.contains("could not", true) ||
                    text.contains("unavailable", true) -> ReceiptStatus.FAILED
                text.startsWith("Blocked", true) || text.contains("blocked", true) -> ReceiptStatus.BLOCKED
                text.contains("UNVERIFIED", true) || text.contains("unverified", true) ||
                    text.contains("accepted", true) -> ReceiptStatus.UNVERIFIED
                else -> ReceiptStatus.INFO
            }
            val action = text.substringBefore(' ').substringBefore('[').trim()
                .ifBlank { "step" }.take(40)
            return AgentReceipt(status, action, text.take(320))
        }
    }
}

enum class LoopDirective { CONTINUE, REPLAN, ASK_USER, COMPLETE, STOP }

/**
 * Loop state for one goal. Executors call [onPlan]/[onAct]/[onObserve];
 * the directive after each observation decides whether the planner replans,
 * asks, completes or stops — instead of that logic being scattered as
 * string checks in the service.
 */
class AgentLoop(
    val goal: String,
    val maxActions: Int = 12,
    val maxReplans: Int = 4,
) {
    var phase: AgentPhase = AgentPhase.PLAN
        private set
    var turns: Int = 0
        private set
    var actions: Int = 0
        private set
    var replans: Int = 0
        private set
    var failureStreak: Int = 0
        private set
    val receipts = mutableListOf<AgentReceipt>()

    fun onPlan(): String {
        turns++
        phase = if (failureStreak > 0) AgentPhase.REPLAN else AgentPhase.PLAN
        return progressLabel("Planning")
    }

    fun onAct(action: String): String {
        actions++
        phase = AgentPhase.ACT
        return progressLabel(action.replace('_', ' '))
    }

    /** Record an observation receipt and decide the next loop move. */
    fun onObserve(receipt: AgentReceipt): LoopDirective {
        receipts += receipt
        phase = AgentPhase.VERIFY
        when (receipt.status) {
            ReceiptStatus.VERIFIED -> failureStreak = 0
            ReceiptStatus.FAILED, ReceiptStatus.BLOCKED -> {
                failureStreak++
                replans++
            }
            ReceiptStatus.UNVERIFIED, ReceiptStatus.INFO -> Unit
        }
        return when {
            actions >= maxActions -> { phase = AgentPhase.FAILED; LoopDirective.STOP }
            failureStreak >= 3 || replans > maxReplans -> { phase = AgentPhase.FAILED; LoopDirective.STOP }
            receipt.status == ReceiptStatus.FAILED || receipt.status == ReceiptStatus.BLOCKED ->
                LoopDirective.REPLAN
            else -> LoopDirective.CONTINUE
        }
    }

    fun onAsk() { phase = AgentPhase.ASK }
    fun onDone() { phase = AgentPhase.DONE }
    fun onFailed() { phase = AgentPhase.FAILED }

    fun progressLabel(step: String): String =
        "Step ${actions.coerceAtLeast(1)}/$maxActions · ${phase.name.lowercase()} · $step"

    fun summary(): String =
        "turns=$turns actions=$actions replans=$replans " +
            "verified=${receipts.count { it.status == ReceiptStatus.VERIFIED }} " +
            "failed=${receipts.count { it.status == ReceiptStatus.FAILED }}"
}

/** Background job with user-visible progress (artifact creation, long chains). */
data class AgentJob(
    val id: String,
    val title: String,
    var status: String = "running",
    var progress: Int = 0,
    var detail: String = "",
) {
    fun label(): String = "$title · $status" +
        if (status == "running") " · $progress%" else if (detail.isNotBlank()) " · $detail" else ""
}

class AgentJobs {
    private val jobs = linkedMapOf<String, AgentJob>()
    @Synchronized fun start(id: String, title: String): AgentJob {
        val job = AgentJob(id, title)
        jobs[id] = job
        // Bound retention: drop oldest finished jobs beyond the cap.
        while (jobs.size > MAX_JOBS) {
            val oldestFinished = jobs.entries.firstOrNull { it.value.status != "running" } ?: break
            jobs.remove(oldestFinished.key)
        }
        return job
    }
    @Synchronized fun update(id: String, progress: Int, detail: String = "") {
        jobs[id]?.let { it.progress = progress.coerceIn(0, 100); if (detail.isNotBlank()) it.detail = detail }
    }
    @Synchronized fun finish(id: String, ok: Boolean, detail: String = "") {
        jobs[id]?.let {
            it.status = if (ok) "done" else "failed"
            it.progress = if (ok) 100 else it.progress
            it.detail = detail
        }
    }
    @Synchronized fun recent(limit: Int = 5): List<AgentJob> = jobs.values.toList().takeLast(limit)
    @Synchronized fun running(): List<AgentJob> = jobs.values.filter { it.status == "running" }

    private companion object { const val MAX_JOBS = 50 }
}

/**
 * Budgeted, redacted, relevance-ranked context assembly for planner turns.
 * Total user-state budget ~7,200 chars (~1,800 tokens); the system prompt
 * carries the (filtered) tool registry separately.
 */
object AgentContext {
    const val MAX_CHARS = 7_200
    private const val SCREEN_BUDGET = 3_400
    private const val RECEIPTS_BUDGET = 1_700
    private const val SESSION_BUDGET = 1_300
    private const val MEMORY_BUDGET = 800

    private val stopWords = setOf(
        "the", "a", "an", "to", "on", "in", "for", "and", "of", "my", "me", "it",
        "this", "that", "please", "with", "from", "into", "open", "send",
    )

    private val tokenSplit = Regex("""[^a-z0-9]+""")
    private val otpPattern = Regex("""(?i)\b(otp|one[ -]?time|verification|security)\s*(code)?\s*[:#]?\s*\d{4,8}\b""")
    private val cardPattern = Regex("""\b(?:\d[ -]?){13,19}\b""")
    private val passwordPattern = Regex("""(?i)(password|passcode|pin)\s*[:=]\s*\S+""")
    private val numberPattern = Regex("""\+?\d[\d\s-]{8,}\d""")

    fun tokens(text: String): Set<String> = text.lowercase()
        .split(tokenSplit)
        .filter { it.length > 2 && it !in stopWords }
        .toSet()

    /** Mask secrets that must never reach a model: OTPs, cards, long digit runs, passwords. */
    fun redact(text: String): String {
        var out = text
        out = out.replace(otpPattern,
            "$1 code [redacted]")
        out = out.replace(cardPattern, "[card redacted]")
        out = out.replace(passwordPattern, "$1: [redacted]")
        out = out.replace(numberPattern) { match ->
            val digits = match.value.count(Char::isDigit)
            if (digits >= 10) "[number …${match.value.filter(Char::isDigit).takeLast(4)}]" else match.value
        }
        return out
    }

    /** Persistent facts ranked by overlap with the goal; recent facts as a small fallback. */
    fun relevantFacts(facts: List<String>, goal: String, budget: Int = MEMORY_BUDGET): List<String> {
        if (facts.isEmpty()) return emptyList()
        val goalTokens = tokens(goal)
        val scored = facts.map { fact -> fact to tokens(fact).intersect(goalTokens).size }
        val relevant = scored.filter { it.second > 0 }
            .sortedByDescending { it.second }.map { it.first }
        val chosen = if (relevant.isNotEmpty()) relevant else facts.takeLast(3)
        val out = mutableListOf<String>()
        var used = 0
        for (fact in chosen) {
            val line = redact(fact).take(240)
            if (used + line.length > budget) break
            out += line; used += line.length
        }
        return out
    }

    /**
     * Screen observation: package/window/focus first, then controls ranked
     * goal-relevant + actionable first, deduplicated, with an omitted count
     * so the model knows the view is partial.
     */
    fun screenBlock(snapshot: String, goal: String, budget: Int = SCREEN_BUDGET): String {
        val lines = snapshot.lines().map(String::trim).filter(String::isNotBlank)
        val header = lines.filter {
            it.startsWith("Package:") || it.startsWith("Window:") || it.startsWith("Focused field:")
        }
        val labels = lines.filter { it.startsWith("- ") }
            .map { it.removePrefix("- ").trim() }.distinct()
        if (labels.isEmpty()) {
            return (header + "(no controls exposed to Accessibility)").joinToString("\n")
        }
        val goalTokens = tokens(goal)
        fun score(label: String): Int {
            var s = tokens(label).intersect(goalTokens).size * 10
            if (label.contains("[tap]")) s += 3
            if (label.contains("[edit]") || label.contains("[focused]")) s += 4
            if (label.contains("[checked]") || label.contains("[selected]")) s += 2
            if (label.contains("[disabled]")) s -= 2
            return s
        }
        // Score once per label; a comparator would re-tokenize per comparison.
        val ranked = labels.withIndex()
            .map { it.value to score(it.value) }
            .sortedByDescending { it.second }
            .map { it.first }
        val out = StringBuilder()
        header.forEach { out.appendLine(redact(it).take(200)) }
        out.appendLine("Controls ([tap]=actionable, [edit]=editable, [focused]/[checked]/[selected]/[disabled] state):")
        var shown = 0
        for (label in ranked) {
            val line = "- " + redact(label).take(140)
            if (out.length + line.length + 1 > budget) break
            out.appendLine(line); shown++
        }
        if (shown < ranked.size) {
            out.appendLine("… ${ranked.size - shown} more controls omitted (scroll or ask if the target is missing)")
        }
        return out.toString().trimEnd()
    }

    fun receiptsBlock(history: List<String>, budget: Int = RECEIPTS_BUDGET): String {
        if (history.isEmpty()) return "(none yet)"
        val receipts = history.map(AgentReceipt::parse)
        // Keep every failure/block (they drive replanning) plus the latest verified steps.
        val kept = receipts.withIndex().filter { (_, r) ->
            r.status == ReceiptStatus.FAILED || r.status == ReceiptStatus.BLOCKED
        }.map { it.value } + receipts.takeLast(8)
        val ordered = kept.distinct()
        val out = StringBuilder()
        for ((i, receipt) in ordered.withIndex()) {
            val line = "${i + 1}. " + redact(receipt.render())
            if (out.length + line.length + 1 > budget) break
            out.appendLine(line)
        }
        return out.toString().trimEnd().ifBlank { "(none yet)" }
    }

    fun sessionBlock(session: String, budget: Int = SESSION_BUDGET): String {
        if (session.isBlank()) return ""
        val lines = session.lines().map(String::trim).filter(String::isNotBlank)
            .takeLast(10).map { redact(it).take(260) }
        val out = StringBuilder()
        for (line in lines.asReversed()) {
            if (out.length + line.length + 1 > budget) break
            out.insert(0, line + "\n")
        }
        return out.toString().trimEnd()
    }

    /** Artifact variables are shown by name/type only — values may be private. */
    fun artifactsBlock(artifacts: Map<String, String>): String {
        if (artifacts.isEmpty()) return ""
        return artifacts.entries.joinToString(", ") { (key, value) ->
            val kind = when {
                value.startsWith("http") -> "verified link"
                key.contains("contact", true) -> value.take(40)
                key.contains("file", true) || key.contains("artifact", true) -> value.take(60)
                else -> "${value.length} chars"
            }
            "\$$key ($kind)"
        }
    }

    fun build(
        goal: String,
        screen: String,
        history: List<String>,
        session: String = "",
        persistentFacts: List<String> = emptyList(),
        pendingQuestion: String = "",
        deviceState: String = "",
        artifacts: Map<String, String> = emptyMap(),
        workspaceFiles: List<String> = emptyList(),
        recipes: String = "",
        loopSummary: String = "",
    ): String {
        val text = buildString {
            appendLine("GOAL: ${goal.take(500)}")
            if (loopSummary.isNotBlank()) appendLine("LOOP: $loopSummary (plan -> act -> observe -> verify; replan on FAILED, never repeat VERIFIED)")
            if (deviceState.isNotBlank()) appendLine("DEVICE: ${deviceState.take(300)}")
            if (pendingQuestion.isNotBlank()) {
                appendLine("PENDING QUESTION (user was asked; their reply fills this slot): ${pendingQuestion.take(300)}")
            }
            val facts = relevantFacts(persistentFacts, goal)
            if (facts.isNotEmpty()) {
                appendLine("USER MEMORY (explicitly remembered; relevant subset):")
                facts.forEach { appendLine("- $it") }
            }
            val sessionText = sessionBlock(session)
            if (sessionText.isNotBlank()) {
                appendLine("RECENT SESSION (commands + outcomes, newest last):")
                appendLine(sessionText)
            }
            if (recipes.isNotBlank()) {
                appendLine("RELEVANT RECIPES (check availability; do not invent success):")
                appendLine(recipes.take(700))
            }
            val artifactText = artifactsBlock(artifacts)
            if (artifactText.isNotBlank()) appendLine("BOUND VARIABLES: $artifactText")
            if (workspaceFiles.isNotEmpty()) {
                appendLine("WORKSPACE FILES (Siz-created artifacts): ${workspaceFiles.take(8).joinToString(", ")}")
            }
            appendLine("RECEIPTS (structured postconditions; VERIFIED=proven, FAILED=replan differently, UNVERIFIED=check screen):")
            appendLine(receiptsBlock(history))
            appendLine("CURRENT SCREEN (observation):")
            append(screenBlock(screen, goal))
        }
        return if (text.length <= MAX_CHARS) text
        else text.take(MAX_CHARS).trimEnd() + "\n…[context trimmed to budget]"
    }
}
