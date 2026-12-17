package com.seekit.siz

/** A measured value or a request handed to Android. Clock intents do not confirm scheduling. */
internal data class DeviceResult(val title: String, val value: String, val status: String, val percent: Int? = null) {
    val summary get() = "$title · $value\n$status"

    companion object {
        fun battery(level: Int, charging: Boolean, saver: Boolean): DeviceResult {
            val state = when {
                level == 100 -> "Fully charged"
                charging -> "Charging"
                else -> "Not charging"
            }
            return DeviceResult("Battery", if (level in 0..100) "$level%" else "Unavailable",
                "$state · Battery saver ${if (saver) "on" else "off"}", level.takeIf { it in 0..100 })
        }

        fun direct(action: DirectAction, description: String): DeviceResult = when (action) {
            is DirectAction.SetAlarm -> {
                val hour = (action.hour % 12).takeUnless { it == 0 } ?: 12
                val minute = action.minute.toString().padStart(2, '0')
                val period = if (action.hour < 12) "AM" else "PM"
                DeviceResult("Alarm", "$hour:$minute $period", clockStatus(action.label))
            }
            is DirectAction.SetTimer -> {
                val duration = buildList {
                    if (action.seconds >= 3600) add("${action.seconds / 3600} hr")
                    if (action.seconds / 60 % 60 > 0) add("${action.seconds / 60 % 60} min")
                    if (action.seconds % 60 > 0) add("${action.seconds % 60} sec")
                }
                DeviceResult("Timer", duration.joinToString(" "), clockStatus(action.label))
            }
            is DirectAction.Audio, is DirectAction.AdjustVolume -> DeviceResult("Sound", description, "Device response")
            is DirectAction.ControlMedia -> DeviceResult("Playback", description, "Command sent")
            else -> DeviceResult("Quick action", description, "Request sent to Android")
        }

        fun device(command: ExtensionCommand, description: String): DeviceResult = when (command) {
            is ExtensionCommand.Brightness -> DeviceResult("Brightness", "${command.percent}%", "Adaptive brightness off", command.percent)
            is ExtensionCommand.Rotation -> DeviceResult("Auto-rotation", if (command.enabled) "On" else "Off", "Setting updated")
            is ExtensionCommand.Torch -> DeviceResult("Flashlight", if (command.enabled) "Turn on" else "Turn off", "Request accepted")
            else -> DeviceResult("Device", description, "Request accepted")
        }

        private fun clockStatus(label: String) = if (label.isBlank()) "Request sent to Clock" else "$label · Request sent to Clock"
    }
}
