package com.seekit.siz

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale
import kotlin.math.max

internal enum class MediaResultAction {
    PLAYBACK_VISIBLE,
    RESULT_ACTIVATED,
    NO_SAFE_MATCH,
}

class VoiceAccessibilityService : AccessibilityService() {
    private data class Candidate(val node: AccessibilityNodeInfo, val actionNode: AccessibilityNodeInfo, val score: Int, val area: Int)
    private data class MediaCandidate(
        val actionNode: AccessibilityNodeInfo,
        val score: Int,
        val top: Int,
        val area: Int,
    )
    // Compiled once: normalize() runs per node label in every tree walk.
    private val nonWordOrSpace = Regex("[^\\p{L}\\p{N} ]")
    private val whitespace = Regex("\\s+")
    @Volatile private var contentRevision = 0L
    private var cachedSnapshotRevision = -1L
    private var cachedSnapshotAt = 0L
    private var cachedSnapshot = ""

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) contentRevision++
    }

    override fun onInterrupt() = Unit

    companion object {
        private const val SNAPSHOT_CACHE_MS = 450L
        /** Reuse a remembered tap point before walking the tree again. Set false to always re-read the UI. */
        private const val USE_UI_MEMORY = true
        @Volatile var instance: VoiceAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun execute(command: VoiceCommand): Boolean = when (command) {
        is VoiceCommand.Tap -> activateBestMatch(command.label, longPress = false)
        is VoiceCommand.LongPress -> activateBestMatch(command.label, longPress = true)
        is VoiceCommand.TypeText -> typeIntoField(command.text)
        VoiceCommand.Submit -> submitFocusedField()
        VoiceCommand.ScrollDown -> scroll(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        VoiceCommand.ScrollUp -> scroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        is VoiceCommand.Swipe -> swipe(command.direction)
        VoiceCommand.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
        VoiceCommand.Home -> performGlobalAction(GLOBAL_ACTION_HOME)
        VoiceCommand.Recents -> performGlobalAction(GLOBAL_ACTION_RECENTS)
        VoiceCommand.Notifications -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        VoiceCommand.QuickSettings -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        VoiceCommand.Screenshot -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        VoiceCommand.LockScreen -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        is VoiceCommand.OpenApp, is VoiceCommand.Wait, is VoiceCommand.Question -> false
    }

    fun visibleControls(limit: Int = 80): List<String> {
        return collectVisibleControls(rootInActiveWindow, limit)
    }

    /** Returns a small in-memory JPEG; secure windows and locked screens are refused by Android. */
    fun captureScreen(local: Boolean = false, callback: (Result<ByteArray>) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) {
            callback(Result.failure(UnsupportedOperationException("Screen images require Android 11 or later.")))
            return
        }
        val receiver = object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                val bytes = runCatching {
                    val buffer = screenshot.hardwareBuffer
                    try {
                        val bitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                            ?: error("Cannot read the captured screen")
                        val factor = minOf(1f, (if (local) 2400f else 1280f) / maxOf(bitmap.width, bitmap.height))
                        val scaled = if (factor < 1f) Bitmap.createScaledBitmap(bitmap,
                            (bitmap.width * factor).toInt().coerceAtLeast(1),
                            (bitmap.height * factor).toInt().coerceAtLeast(1), true) else bitmap
                        try { ByteArrayOutputStream().use { stream ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, if (local) 94 else 68, stream)
                            stream.toByteArray().also { require(local || it.size <= 1_200_000) { "Screen image exceeds upload limit" } }
                        } } finally { if (scaled !== bitmap) scaled.recycle(); bitmap.recycle() }
                    } finally { buffer.close() }
                }
                callback(bytes)
            }
            override fun onFailure(errorCode: Int) {
                callback(Result.failure(IllegalStateException("Screen capture unavailable (Android code $errorCode); the app may block screenshots.")))
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                val windowId = rootInActiveWindow?.windowId ?: error("No active app window")
                takeScreenshotOfWindow(windowId, mainExecutor, receiver)
            } else takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, receiver)
        }.onFailure { callback(Result.failure(it)) }
    }

    private fun collectVisibleControls(root: AccessibilityNodeInfo?, limit: Int): List<String> {
        val values = linkedSetOf<String>()
        walk(root) { node ->
            if (!node.isVisibleToUser || node.isPassword) return@walk true
            val actionable = node.isClickable || node.isLongClickable || clickableAncestor(node) != null
            // State tags make the observation harness-grade: the planner can
            // tell an editable/focused/checked/disabled control from a label
            // instead of guessing (and tapping the search field to submit).
            val tags = buildString {
                if (actionable) append("[tap]")
                if (node.isEditable) append("[edit]")
                if (node.isFocused) append("[focused]")
                if (node.isCheckable && node.isChecked) append("[checked]")
                if (node.isSelected) append("[selected]")
                if (!node.isEnabled) append("[disabled]")
                if (node.isScrollable) append("[scroll]")
                if (isNotEmpty()) append(' ')
            }
            semanticMetadata(node).forEach { value ->
                value.trim().takeIf(String::isNotBlank)?.let {
                    values += tags + it
                }
            }
            if (values.size >= limit) return@walk false
            true
        }
        return values.take(limit)
    }

    fun screenSnapshot(limit: Int = 80): String {
        val revision = contentRevision
        val now = SystemClock.elapsedRealtime()
        if (cachedSnapshotRevision == revision && cachedSnapshot.isNotBlank() && now - cachedSnapshotAt < SNAPSHOT_CACHE_MS) {
            return cachedSnapshot
        }
        val root = rootInActiveWindow
        val packageName = root?.packageName?.toString().orEmpty().ifBlank { "unknown" }
        val controls = collectVisibleControls(root, limit)
        val windowTitle = if (Build.VERSION.SDK_INT >= 28) root?.paneTitle?.toString()?.trim() else null
        val focused = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?.takeIf { it.isEditable && !it.isPassword }
        return buildString {
            appendLine("Package: $packageName")
            if (!windowTitle.isNullOrBlank()) appendLine("Window: ${windowTitle.take(120)}")
            if (focused != null) {
                val hint = focused.hintText?.toString()?.trim().orEmpty()
                val text = focused.text?.toString()?.trim().orEmpty()
                appendLine(
                    "Focused field:" +
                        (if (hint.isNotBlank()) " hint=\"${hint.take(80)}\"" else "") +
                        (if (text.isNotBlank()) " text=\"${text.take(120)}\"" else " (empty)")
                )
            }
            appendLine("Visible labels:")
            if (controls.isEmpty()) append("(none exposed to Accessibility)")
            else controls.forEach { appendLine("- ${it.replace('\n', ' ').take(120)}") }
        }.take(8_000).also {
            cachedSnapshot = it
            cachedSnapshotRevision = revision
            cachedSnapshotAt = now
        }
    }

    fun hasEditableField(): Boolean = findFirst(rootInActiveWindow) { it.isEditable } != null

    /** True while the user/planner is still editing (e.g. search suggestions), not on a results list. */
    fun hasFocusedEditableField(): Boolean =
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isEditable == true

    /** Current text of the focused (or first) editable field, for postcondition receipts. */
    fun focusedFieldText(): String? {
        val root = rootInActiveWindow ?: return null
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: findFirst(root) { it.isEditable } ?: return null
        return field.text?.toString()
    }

    /** Click-to-focus the first editable field (e.g. WhatsApp compose box). */
    fun focusEditableField(): Boolean {
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: findFirst(root) { it.isEditable && it.isVisibleToUser } ?: return false
        return field.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
            field.performAction(AccessibilityNodeInfo.ACTION_FOCUS) ||
            gestureAt(field, 70L)
    }

    /** ACTION_PASTE into the focused editable field; caller must read back. */
    fun pasteIntoFocusedField(): Boolean {
        if (!focusEditableField()) return false
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: findFirst(root) { it.isEditable } ?: return false
        return field.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }

    /**
     * Submit a search query with every safe route, in order: IME enter,
     * exact suggestion row for the query, then exact Search/Go button.
     * Never taps the editable field or its clear button. Caller verifies
     * that a results page actually appeared.
     */
    fun submitSearch(query: String): Boolean {
        if (submitFocusedField()) return true
        val q = query.trim()
        if (q.isNotBlank() && tapExactLabel(q) == 1) return true
        return listOf("Search", "Go", "Search Google").any { tapExactLabel(it) == 1 }
    }

    /**
     * Handles the common provider hand-off where a media intent opens a search
     * result list instead of beginning playback. Only a visible result whose
     * label matches the requested query is eligible; toolbar/search controls,
     * ads, and bottom navigation are deliberately excluded.
     */
    internal fun advanceMediaResult(query: String): MediaResultAction {
        if (MediaUiHeuristics.hasPlaybackEvidence(screenSnapshot(120))) {
            return MediaResultAction.PLAYBACK_VISIBLE
        }
        return if (activateFirstMediaResult(query)) {
            MediaResultAction.RESULT_ACTIVATED
        } else {
            MediaResultAction.NO_SAFE_MATCH
        }
    }

    private fun activateFirstMediaResult(query: String): Boolean {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isBlank()) return false
        val displayHeight = resources.displayMetrics.heightPixels
        val displayArea = resources.displayMetrics.widthPixels * displayHeight
        val minimumTop = (displayHeight * 0.12f).toInt()
        val maximumTop = (displayHeight * 0.92f).toInt()
        val candidates = mutableListOf<MediaCandidate>()
        val seenBounds = hashSetOf<String>()

        walk(rootInActiveWindow) { node ->
            if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) return@walk true
            val labels = semanticMetadata(node).map(::normalize).filter(String::isNotBlank)
            val score = labels.maxOfOrNull { matchScore(normalizedQuery, it) } ?: 0
            if (score < 68 || labels.any(::isUnsafeMediaLabel)) return@walk true

            val actionNode = clickableAncestor(node) ?: return@walk true
            if (actionNode.isEditable || !actionNode.isEnabled) return@walk true
            val bounds = android.graphics.Rect().also(actionNode::getBoundsInScreen)
            val area = bounds.width() * bounds.height()
            if (bounds.isEmpty || bounds.top < minimumTop || bounds.top > maximumTop || area > displayArea * 0.80f) {
                return@walk true
            }
            val key = "${bounds.left}:${bounds.top}:${bounds.right}:${bounds.bottom}"
            if (seenBounds.add(key)) candidates += MediaCandidate(actionNode, score, bounds.top, area)
            true
        }

        // "First result" means the highest safe query-matching card, not the
        // lower card with the shortest/exact title.
        val best = candidates.minWithOrNull(
            compareBy<MediaCandidate> { it.top }
                .thenByDescending { it.score }
                .thenBy { it.area }
        ) ?: return false
        return best.actionNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
            clickNearestParent(best.actionNode) || gestureAt(best.actionNode, 70L)
    }

    private fun isUnsafeMediaLabel(label: String): Boolean {
        if (label.isBlank()) return true
        val exactControls = setOf(
            "search", "voice search", "back", "home", "shorts", "subscriptions", "library", "you",
            "more actions", "filters", "clear search query",
        )
        return label in exactControls || label == "ad" || label.contains("sponsored") ||
            label.contains("search suggestion") || label.startsWith("ad ")
    }


    /** Exact-label tap, bypassing UiMemory/fuzzy scoring. Returns match count tapped (0/1), -1 if ambiguous. */
    internal fun tapExactLabel(label: String): Int {
        val wanted = normalize(label); if (wanted.isBlank()) return 0
        val matches = mutableListOf<AccessibilityNodeInfo>()
        val seen = hashSetOf<String>()
        walk(rootInActiveWindow) { node ->
            if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) return@walk true
            if (semanticMetadata(node).any { normalize(it) == wanted }) {
                val action = clickableAncestor(node)
                if (action != null && !action.isEditable) {
                    val b = android.graphics.Rect().also(action::getBoundsInScreen)
                    if (seen.add("${b.left}:${b.top}:${b.right}:${b.bottom}")) matches += action
                }
            }; true
        }
        if (matches.size != 1) return if (matches.isEmpty()) 0 else -1
        val t = matches[0]
        return if (t.performAction(AccessibilityNodeInfo.ACTION_CLICK) || clickNearestParent(t) || gestureAt(t, 70L)) 1 else 0
    }

    /** Tap overflow (three dots) of topmost query-matching YouTube result card. */
    internal fun tapResultOverflow(query: String): Boolean {
        if (rootInActiveWindow?.packageName?.toString() != "com.google.android.youtube") return false
        val q = normalize(query); if (q.isBlank()) return false
        var bestTop = Int.MAX_VALUE; var bestBottom = 0
        walk(rootInActiveWindow) { node ->
            if (!node.isVisibleToUser || node.isEditable) return@walk true
            val labels = semanticMetadata(node).map(::normalize)
            if (labels.any(::isUnsafeMediaLabel)) return@walk true
            val score = labels.maxOfOrNull { matchScore(q, it) } ?: 0
            if (score >= 68) {
                val b = android.graphics.Rect().also(node::getBoundsInScreen)
                if (!b.isEmpty && b.top < bestTop) { bestTop = b.top; bestBottom = b.bottom }
            }; true
        }
        if (bestTop == Int.MAX_VALUE) return false
        var target: AccessibilityNodeInfo? = null; var targetRight = -1
        walk(rootInActiveWindow) { node ->
            if (!node.isVisibleToUser || !node.isEnabled || node.isEditable) return@walk true
            val labels = semanticMetadata(node).map(::normalize)
            if (labels.none { it == "more actions" || it.contains("overflow") }) return@walk true
            val action = clickableAncestor(node) ?: return@walk true
            val b = android.graphics.Rect().also(action::getBoundsInScreen)
            // Overflow sits in same card band (allow title/menu vertical offset).
            if (b.top >= bestTop - 40 && b.top <= bestBottom + 240 && b.right > targetRight) {
                target = action; targetRight = b.right
            }; true
        }
        val t = target ?: return false
        return t.performAction(AccessibilityNodeInfo.ACTION_CLICK) || clickNearestParent(t) || gestureAt(t, 70L)
    }

    private fun activateBestMatch(
        query: String,
        longPress: Boolean,
        excludeEditable: Boolean = TapTargetPolicy.excludeEditableFor(query),
        excludeLabels: Set<String> = emptySet(),
        exactLabelOnly: Boolean = false,
    ): Boolean {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isBlank()) return false
        // Generic search/send/submit taps must re-read the tree: a remembered
        // point could now be the editable field holding the query.
        val useMemory = USE_UI_MEMORY && !excludeEditable && excludeLabels.isEmpty() && !exactLabelOnly
        // Fast path: this label was tapped in this app moments ago, so skip the tree walk entirely.
        if (!longPress && useMemory) {
            val activePackage = rootInActiveWindow?.packageName?.toString().orEmpty()
            if (activePackage.isNotBlank()) {
                val now = SystemClock.uptimeMillis()
                UiMemory.recall(activePackage, normalizedQuery, now)?.let { remembered ->
                    if (gestureAt(remembered.point.x, remembered.point.y, 70L)) {
                        UiMemory.remember(activePackage, normalizedQuery, remembered.point.x, remembered.point.y, now)
                        return true
                    }
                    UiMemory.forget(activePackage, normalizedQuery)
                }
            }
        }
        val queryVariants = queryVariants(normalizedQuery)
        val candidates = mutableListOf<Candidate>()
        walk(rootInActiveWindow) { node ->
            if (!node.isVisibleToUser) return@walk true
            val direct = metadata(node)
            val nearby = buildList {
                for (index in 0 until minOf(node.childCount, 12)) node.getChild(index)?.let { addAll(metadata(it)) }
                node.parent?.let { parent ->
                    addAll(metadata(parent))
                    for (index in 0 until minOf(parent.childCount, 16)) parent.getChild(index)?.takeIf { it != node }?.let { addAll(metadata(it)) }
                }
            }
            val directScore = direct.maxOfOrNull { rawLabel ->
                val label = normalize(rawLabel)
                queryVariants.maxOf { (variant, penalty) -> matchScore(variant, label) - penalty }
            } ?: 0
            val contextScore = nearby.maxOfOrNull { rawLabel ->
                val label = normalize(rawLabel)
                queryVariants.maxOf { (variant, penalty) -> matchScore(variant, label) - penalty - 18 }
            } ?: 0
            val actionNode = clickableAncestor(node) ?: node
            if (TapTargetPolicy.shouldExclude(
                    query, direct, node.isEditable, actionNode.isEditable, excludeEditable, excludeLabels,
                )
            ) return@walk true
            if (exactLabelOnly && direct.none { TapTargetPolicy.isExactGenericLabel(query, it) }) {
                return@walk true
            }
            // For generic controls only the node's own label counts: a container
            // must not score "search" from the editable field inside it.
            val score = if (excludeEditable) directScore else maxOf(directScore, contextScore)
            if (score > 0) {
                val bounds = android.graphics.Rect().also(node::getBoundsInScreen)
                candidates += Candidate(node, actionNode, score, bounds.width() * bounds.height())
            }
            true
        }
        val best = candidates.maxByOrNull {
            it.score * 1000 + when {
                it.actionNode.isClickable -> 120
                !excludeEditable && (it.actionNode.isEditable || it.actionNode.isFocusable) -> 80
                else -> 0
            } - (it.area / 20_000)
        } ?: return false
        if (best.score < 68) return false
        val target = best.actionNode
        val targetBounds = android.graphics.Rect().also(target::getBoundsInScreen)
        val performed = if (longPress) {
            target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) || gestureAt(target, 700L)
        } else {
            if (target.isEditable || target.isFocusable) {
                target.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
                    target.performAction(AccessibilityNodeInfo.ACTION_FOCUS) || gestureAt(target, 70L)
            } else {
                target.performAction(AccessibilityNodeInfo.ACTION_CLICK) || clickNearestParent(target) || gestureAt(target, 70L)
            }
        }
        // Learn the label → point pair so the next "tap <label>" skips this walk.
        if (performed && !longPress && useMemory && !targetBounds.isEmpty) {
            val activePackage = rootInActiveWindow?.packageName?.toString().orEmpty()
            if (activePackage.isNotBlank()) {
                UiMemory.remember(
                    activePackage, normalizedQuery,
                    targetBounds.exactCenterX().toInt(), targetBounds.exactCenterY().toInt(),
                    SystemClock.uptimeMillis(),
                )
            }
        }
        return performed
    }

    private fun clickNearestParent(node: AccessibilityNodeInfo): Boolean {
        var parent = node.parent
        var depth = 0
        while (parent != null && depth < 3) {
            if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            parent = parent.parent
            depth++
        }
        return false
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(5) {
            if (current?.isClickable == true || current?.isLongClickable == true) return current
            current = current?.parent
        }
        return null
    }

    private fun metadata(node: AccessibilityNodeInfo): List<String> = buildList {
        listOf(node.text, node.contentDescription, node.hintText, node.className).forEach { it?.toString()?.let(::add) }
        if (Build.VERSION.SDK_INT >= 28) {
            node.paneTitle?.toString()?.let(::add)
            node.tooltipText?.toString()?.let(::add)
        }
        if (Build.VERSION.SDK_INT >= 30) node.stateDescription?.toString()?.let(::add)
        node.viewIdResourceName?.substringAfterLast('/')?.replace('_', ' ')?.let(::add)
        if (node.isChecked) add("checked")
        if (node.isSelected) add("selected")
        if (!node.isEnabled) add("disabled")
    }

    private fun semanticMetadata(node: AccessibilityNodeInfo): List<String> = buildList {
        listOf(node.text, node.contentDescription, node.hintText).forEach { it?.toString()?.let(::add) }
        if (Build.VERSION.SDK_INT >= 28) {
            node.paneTitle?.toString()?.let(::add)
            node.tooltipText?.toString()?.let(::add)
        }
        if (Build.VERSION.SDK_INT >= 30) node.stateDescription?.toString()?.let(::add)
        node.viewIdResourceName?.substringAfterLast('/')?.replace('_', ' ')?.let(::add)
    }

    /**
     * Sets [text] and verifies it actually landed in the field. If the first
     * attempt focused the wrong node or the text did not stick, re-find the
     * editable field, click-to-focus it, and retry once.
     */
    private fun typeIntoField(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: findFirst(root) { it.isEditable } ?: return false
        if (setFieldText(field, text, clickToFocus = false)) return true
        // Retry the same field (never a different editable on multi-field
        // screens), this time click-to-focus first in case focus did not take.
        val retryField = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?.takeIf { it.isEditable } ?: field
        return setFieldText(retryField, text, clickToFocus = true)
    }

    private fun setFieldText(field: AccessibilityNodeInfo, text: String, clickToFocus: Boolean): Boolean {
        if (clickToFocus) field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        if (!field.isFocused) field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        // Password fields report masked text; the accepted SET_TEXT is the proof there.
        if (field.isPassword) return true
        if (TapTargetPolicy.typedTextLanded(text, field.text?.toString(), field.hintText?.toString())) {
            return true
        }
        // The node may be stale after the edit; re-read a fresh editable field.
        val fresh = rootInActiveWindow?.let { root ->
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
                ?: findFirst(root) { it.isEditable }
        }
        return fresh != null &&
            TapTargetPolicy.typedTextLanded(text, fresh.text?.toString(), fresh.hintText?.toString())
    }

    private fun submitFocusedField(): Boolean {
        val root = rootInActiveWindow ?: return false
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }
            ?: findFirst(root) { it.isEditable } ?: return false
        if (Build.VERSION.SDK_INT >= 30 && field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) return true
        // Fallback buttons only: never tap the editable field itself, a node
        // labelled with its hint/current text, or its clear-query button.
        // Tapping any of those is how the planner deleted its own query.
        val excludeLabels = listOfNotNull(field.hintText?.toString(), field.text?.toString())
            .map(TapTargetPolicy::normalize).filter(String::isNotBlank).toSet()
        return listOf("search", "send", "go").any { label ->
            activateBestMatch(
                label, longPress = false,
                excludeEditable = true, excludeLabels = excludeLabels, exactLabelOnly = true,
            )
        }
    }

    private fun scroll(action: Int): Boolean {
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        return findScrollable(focused)?.performAction(action)
            ?: findScrollable(rootInActiveWindow)?.performAction(action)
            ?: false
    }

    private fun swipe(direction: SwipeDirection): Boolean {
        val metrics = resources.displayMetrics
        val cx = metrics.widthPixels / 2f
        val cy = metrics.heightPixels / 2f
        val dx = metrics.widthPixels * .32f
        val dy = metrics.heightPixels * .28f
        val (sx, sy, ex, ey) = when (direction) {
            SwipeDirection.UP -> floatArrayOf(cx, cy + dy, cx, cy - dy)
            SwipeDirection.DOWN -> floatArrayOf(cx, cy - dy, cx, cy + dy)
            SwipeDirection.LEFT -> floatArrayOf(cx + dx, cy, cx - dx, cy)
            SwipeDirection.RIGHT -> floatArrayOf(cx - dx, cy, cx + dx, cy)
        }
        val path = Path().apply { moveTo(sx, sy); lineTo(ex, ey) }
        return dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 320)).build(), null, null)
    }

    private fun gestureAt(node: AccessibilityNodeInfo, duration: Long): Boolean {
        val bounds = android.graphics.Rect().also(node::getBoundsInScreen)
        if (bounds.isEmpty) return false
        return gestureAt(bounds.exactCenterX(), bounds.exactCenterY(), duration)
    }

    private fun gestureAt(x: Float, y: Float, duration: Long): Boolean {
        val path = Path().apply { moveTo(x, y) }
        return dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration)).build(), null, null)
    }

    private fun gestureAt(x: Int, y: Int, duration: Long): Boolean = gestureAt(x.toFloat(), y.toFloat(), duration)

    private fun findScrollable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? = findFirst(node) { it.isScrollable }

    private fun findFirst(node: AccessibilityNodeInfo?, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        node ?: return null
        if (test(node)) return node
        for (index in 0 until node.childCount) findFirst(node.getChild(index), test)?.let { return it }
        return null
    }

    private fun walk(node: AccessibilityNodeInfo?, visit: (AccessibilityNodeInfo) -> Boolean) {
        node ?: return
        val stack = java.util.ArrayDeque<AccessibilityNodeInfo>()
        stack.add(node)
        var visited = 0
        while (stack.isNotEmpty() && visited++ < 600) {
            val current = stack.removeLast()
            if (!visit(current)) continue
            for (index in current.childCount - 1 downTo 0) current.getChild(index)?.let(stack::add)
        }
    }

    private fun normalize(value: String): String = value.lowercase(Locale.getDefault())
        .replace(nonWordOrSpace, " ").replace(whitespace, " ").trim()

    private fun queryVariants(query: String): List<Pair<String, Int>> {
        val variants = mutableListOf(query to 0)
        when (query) {
            "search" -> variants += listOf(
                "ask google" to 4,
                "search google" to 5,
                "search or type url" to 6,
                "search box" to 7
            )
            "send" -> variants += listOf("send message" to 4, "submit" to 6)
        }
        return variants
    }

    private fun matchScore(query: String, label: String): Int {
        if (label.isBlank()) return 0
        if (query == label) return 100
        if (label.startsWith(query) || query.startsWith(label)) return 86
        if (label.contains(query) || query.contains(label)) return 74
        val q = query.split(' ').toSet()
        val l = label.split(' ').toSet()
        val intersection = q.intersect(l).size
        if (intersection > 0) return 45 + (35 * intersection / max(q.size, l.size))
        // Similarity >= .67 is impossible when lengths differ by >33%.
        if (minOf(query.length, label.length) * 3 < max(query.length, label.length) * 2) return 0
        val distance = levenshtein(query, label)
        val similarity = 1f - distance.toFloat() / max(query.length, label.length)
        return if (similarity >= .67f) (similarity * 60).toInt() else 0
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(
                current[j] + 1,
                previous[j + 1] + 1,
                previous[j] + if (a[i] == b[j]) 0 else 1
            )
            previous = current
        }
        return previous[b.length]
    }

}
