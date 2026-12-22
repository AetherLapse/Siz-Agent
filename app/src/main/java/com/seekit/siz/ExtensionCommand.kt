package com.seekit.siz

sealed interface ExtensionCommand {
    data class AppInfo(val app: String) : ExtensionCommand
    data class Call(val recipient: String, val simSlot: Int? = null) : ExtensionCommand
    data class Brightness(val percent: Int) : ExtensionCommand
    data class Rotation(val enabled: Boolean) : ExtensionCommand
    data class Torch(val enabled: Boolean) : ExtensionCommand
    data object Battery : ExtensionCommand
    data class Notifications(val summarize: Boolean) : ExtensionCommand
    data class Reply(val sender: String, val text: String) : ExtensionCommand
    data class Screen(val language: String? = null) : ExtensionCommand
}

object ExtensionCommandParser {
    // Compiled once: parse() runs on every utterance, and Regex(String)
    // recompiles the pattern on each call.
    private fun match(regex: Regex, text: String) = regex.matchEntire(text)
    private val appInfo = Regex("""^(?:show|open)\s+app\s+(?:info|permissions)\s+for\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val call = Regex("""^(?:call|phone)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val brightness = Regex("""^(?:set\s+)?brightness(?:\s+to)?\s+(\d{1,3})\s*(?:%|percent)?$""", RegexOption.IGNORE_CASE)
    private val torchA = Regex("""^(?:turn\s+)?(?:the\s+)?(?:flashlight|torch)\s+(on|off)$""", RegexOption.IGNORE_CASE)
    private val torchB = Regex("""^turn\s+(on|off)\s+(?:the\s+)?(?:flashlight|torch)$""", RegexOption.IGNORE_CASE)
    private val rotation = Regex("""^(?:turn\s+)?(?:auto[ -]?)?rotation\s+(on|off)$""", RegexOption.IGNORE_CASE)
    private val reply = Regex("""^reply\s+to\s+(.+?)\s+saying\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val translate = Regex("""^translate\s+(?:this|this page|my screen|this screen)\s+(?:to|into)\s+([\p{L} -]{2,40})$""", RegexOption.IGNORE_CASE)
    private val screen = Regex(
        """[\p{P}\s]*(?:please\s+)?(?:(?:summari[sz]e|describe|read|scan|explain|analyse|analys[ei]s|analyze)\s+(?:(?:my|this|the)\s+)?(?:screen|page|display|image|screenshot)|what(?:\s+is|['’]s)\s+on\s+(?:(?:my|this|the)\s+)?(?:screen|display)|what\s+(?:do|can)\s+you\s+see)(?:\s+for\s+me)?(?:\s+please)?[\p{P}\s]*""",
        RegexOption.IGNORE_CASE,
    )
    fun parse(raw: String): ExtensionCommand? {
        val text = CommandText.normalize(raw).trim().trimEnd('.', '?')
        match(appInfo, text)?.let {
            return ExtensionCommand.AppInfo(it.groupValues[1].trim())
        }
        match(call, text)?.let {
            val (recipient, slot) = SimSelector.split(it.groupValues[1])
            return ExtensionCommand.Call(recipient, slot)
        }
        match(brightness, text)?.let {
            return it.groupValues[1].toInt().takeIf { value -> value in 1..100 }?.let { value -> ExtensionCommand.Brightness(value) }
        }
        match(torchA, text)?.let {
            return ExtensionCommand.Torch(it.groupValues[1].equals("on", true))
        }
        match(torchB, text)?.let {
            return ExtensionCommand.Torch(it.groupValues[1].equals("on", true))
        }
        match(rotation, text)?.let {
            return ExtensionCommand.Rotation(it.groupValues[1].equals("on", true))
        }
        match(reply, text)?.let {
            return ExtensionCommand.Reply(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        match(translate, text)?.let {
            return ExtensionCommand.Screen(it.groupValues[1].trim())
        }
        return when (text.lowercase()) {
            "battery", "battery level", "what's my battery", "check battery", "check the battery", "check my battery", "check the battery level", "check battery level" -> ExtensionCommand.Battery
            "read notifications", "read my notifications" -> ExtensionCommand.Notifications(false)
            "summarize notifications", "summarise notifications", "summarize my notifications" -> ExtensionCommand.Notifications(true)
            else -> if (isScreenRequest(text)) ExtensionCommand.Screen() else null
        }
    }

    private fun isScreenRequest(text: String): Boolean = match(screen, text) != null
}
