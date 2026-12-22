package com.seekit.siz

import android.content.Context
import java.io.File

/**
 * Siz's workspace: app-private files for artifacts the agent creates
 * (docs, notes, drafts) — the phone equivalent of a harness working
 * directory. No storage permission needed; files stay inside Siz until the
 * user shares/exports them. Names are sanitized, content is size-capped,
 * and listing returns names only (never contents) for prompt context.
 */
internal class SizWorkspace(context: Context) {
    private val dir: File = File(context.filesDir, "siz-workspace").apply { mkdirs() }

    data class Artifact(val name: String, val bytes: Long, val modifiedAt: Long)

    fun writeTextArtifact(title: String, content: String, format: String = "md"): Artifact {
        val ext = format.lowercase().filter(Char::isLetterOrDigit).take(8)
            .ifBlank { "md" }.let { if (it in ALLOWED_EXT) it else "txt" }
        val base = slug(title).ifBlank { "artifact" }
        var file = File(dir, "$base.$ext")
        if (file.exists()) file = File(dir, "$base-${System.currentTimeMillis() % 100_000}.$ext")
        val capped = content.take(MAX_CHARS)
        file.writeText(capped, Charsets.UTF_8)
        // Read back: an artifact only counts when the bytes are really there.
        check(file.exists() && file.length() > 0L) { "Artifact write could not be verified" }
        return Artifact(file.name, file.length(), file.lastModified())
    }

    fun recent(limit: Int = 8): List<Artifact> = dir.listFiles()
        .orEmpty()
        .filter { it.isFile }
        .sortedByDescending { it.lastModified() }
        .take(limit)
        .map { Artifact(it.name, it.length(), it.lastModified()) }

    fun recentNames(limit: Int = 8): List<String> = recent(limit).map { it.name }

    companion object {
        const val MAX_CHARS = 200_000
        private val ALLOWED_EXT = setOf("md", "txt", "html", "csv", "json", "ics")

        internal fun slug(title: String): String = title.lowercase().replace("&", " and ")
            .replace(Regex("""[^a-z0-9]+"""), "-")
            .trim('-')
            .take(48)
            .trim('-')
    }
}
