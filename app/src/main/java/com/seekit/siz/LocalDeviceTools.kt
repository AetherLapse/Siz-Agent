package com.seekit.siz

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat

class LocalDeviceTools(private val context: Context) {
    private fun allowed(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    private fun unlocked() = !context.getSystemService(KeyguardManager::class.java).isDeviceLocked

    fun battery(): String {
        val manager = context.getSystemService(BatteryManager::class.java)
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (level in 0..100) "Battery $level% · ${if (manager.isCharging) "charging" else "not charging"}" else "Battery level is unavailable."
    }

    fun change(command: ExtensionCommand): String {
        check(unlocked()) { "Unlock your phone first." }
        return when (command) {
            is ExtensionCommand.Brightness -> {
                check(Settings.System.canWrite(context)) { "Allow Modify system settings in Siz settings first." }
                val resolver = context.contentResolver
                check(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL))
                check(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, (command.percent * 255 / 100).coerceIn(1, 255)))
                "Brightness set to ${command.percent}%. Adaptive brightness is off."
            }
            is ExtensionCommand.Rotation -> {
                check(Settings.System.canWrite(context)) { "Allow Modify system settings in Siz settings first." }
                check(Settings.System.putInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (command.enabled) 1 else 0))
                "Auto-rotation ${if (command.enabled) "enabled" else "disabled"}."
            }
            is ExtensionCommand.Torch -> {
                check(allowed(Manifest.permission.CAMERA)) { "Grant flashlight camera access in Siz settings first." }
                val camera = context.getSystemService(CameraManager::class.java)
                val id = camera.cameraIdList.firstOrNull { camera.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                    ?: error("No flashlight is available.")
                camera.setTorchMode(id, command.enabled)
                "Flashlight ${if (command.enabled) "on" else "off"} request accepted."
            }
            else -> error("Unsupported device change")
        }
    }

    data class CallTarget(val name: String, val number: String)
    fun resolveCall(recipient: String): CallTarget {
        check(unlocked()) { "Unlock your phone before looking up contacts." }
        check(allowed(Manifest.permission.CALL_PHONE)) { "Grant call access in Siz settings first." }
        if (Regex("[+0-9][0-9 ()-]{2,30}").matches(recipient)) {
            return CallTarget(recipient, recipient.replace(Regex("[^+0-9]"), ""))
        }
        check(allowed(Manifest.permission.READ_CONTACTS)) { "Grant contacts access in Siz settings first." }
        val numbers = mutableListOf<CallTarget>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} = ? COLLATE NOCASE",
            arrayOf(recipient), null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val number = cursor.getString(1).orEmpty().replace(Regex("[^+0-9]"), "")
                if (number.isNotBlank()) numbers += CallTarget(cursor.getString(0).orEmpty(), number)
            }
        }
        val distinct = numbers.distinctBy { it.number }
        require(distinct.size == 1) {
            if (distinct.isEmpty()) "No exact contact named $recipient. Say the saved name or phone number."
            else "Several numbers match $recipient. Please say the phone number to use."
        }
        return distinct.single()
    }

    fun call(target: CallTarget): String {
        check(unlocked() && allowed(Manifest.permission.CALL_PHONE)) { "Unlock your phone and grant call access first." }
        // Android handles SIM selection, emergency-number restrictions and Telecom UI.
        context.startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", target.number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Call request sent for ${target.name}. Choose a SIM if Android asks."
    }
}
