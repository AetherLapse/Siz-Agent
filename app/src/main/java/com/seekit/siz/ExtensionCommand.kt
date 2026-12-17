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
    private fun match(regex: String, text: String) = Regex(regex, RegexOption.IGNORE_CASE).matchEntire(text)
    fun parse(raw: String): ExtensionCommand? {
        val text = CommandText.normalize(raw).trim().trimEnd('.', '?')
        match("""^(?:show|open)\s+app\s+(?:info|permissions)\s+for\s+(.+)$""", text)?.let {
            return ExtensionCommand.AppInfo(it.groupValues[1].trim())
        }
        match("""^(?:call|phone)\s+(.+)$""", text)?.let {
            val (recipient, slot) = SimSelector.split(it.groupValues[1])
            return ExtensionCommand.Call(recipient, slot)
        }
        match("""^(?:set\s+)?brightness(?:\s+to)?\s+(\d{1,3})\s*(?:%|percent)?$""", text)?.let {
            return it.groupValues[1].toInt().takeIf { value -> value in 1..100 }?.let { value -> ExtensionCommand.Brightness(value) }
        }
        match("""^(?:turn\s+)?(?:the\s+)?(?:flashlight|torch)\s+(on|off)$""", text)?.let {
            return ExtensionCommand.Torch(it.groupValues[1].equals("on", true))
        }
        match("""^turn\s+(on|off)\s+(?:the\s+)?(?:flashlight|torch)$""", text)?.let {
            return ExtensionCommand.Torch(it.groupValues[1].equals("on", true))
        }
        match("""^(?:turn\s+)?(?:auto[ -]?)?rotation\s+(on|off)$""", text)?.let {
            return ExtensionCommand.Rotation(it.groupValues[1].equals("on", true))
        }
        match("""^reply\s+to\s+(.+?)\s+saying\s+(.+)$""", text)?.let {
            return ExtensionCommand.Reply(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        match("""^translate\s+(?:this|this page|my screen|this screen)\s+(?:to|into)\s+([\p{L} -]{2,40})$""", text)?.let {
            return ExtensionCommand.Screen(it.groupValues[1].trim())
        }
        return when (text.lowercase()) {
            "battery", "battery level", "what's my battery", "check battery", "check the battery", "check my battery", "check the battery level", "check battery level" -> ExtensionCommand.Battery
            "read notifications", "read my notifications" -> ExtensionCommand.Notifications(false)
            "summarize notifications", "summarise notifications", "summarize my notifications" -> ExtensionCommand.Notifications(true)
            else -> if (isScreenRequest(text)) ExtensionCommand.Screen() else null
        }
    }

    private fun isScreenRequest(text: String): Boolean = match(
        """[\p{P}\s]*(?:please\s+)?(?:""" +
            """(?:summari[sz]e|describe|read|scan|explain|analyse|analys[ei]s|analyze)\s+(?:(?:my|this|the)\s+)?(?:screen|page|display|image|screenshot)|""" +
            """what(?:\s+is|['’]s)\s+on\s+(?:(?:my|this|the)\s+)?(?:screen|display)|""" +
            """what\s+(?:do|can)\s+you\s+see""" +
            """)(?:\s+for\s+me)?(?:\s+please)?[\p{P}\s]*""",
        text,
    ) != null
}
