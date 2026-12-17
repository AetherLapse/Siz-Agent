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

    internal fun battery(): DeviceResult {
        val manager = context.getSystemService(BatteryManager::class.java)
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val saver = context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode
        return DeviceResult.battery(level, manager.isCharging, saver)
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

    data class CallTarget(val name: String, val number: String, val simSlot: Int? = null)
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
        val uri = Uri.fromParts("tel", target.number, null)

        // An explicit SIM is a routing instruction: place the call on that phone account instead of letting
        // Android raise its own "which SIM?" prompt.
        if (target.simSlot != null) {
            val handle = phoneAccountForSlot(target.simSlot)
            if (handle != null) {
                val extras = android.os.Bundle().apply {
                    putParcelable(android.telecom.TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle)
                }
                runCatching { telecom().placeCall(uri, extras) }.onSuccess {
                    return "Calling ${target.name} on SIM ${target.simSlot + 1}."
                }
            }
        }
        context.startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return if (target.simSlot != null) {
            "Android could not route to SIM ${target.simSlot + 1}, so it will ask you to choose."
        } else {
            "Call request sent for ${target.name}. Choose a SIM if Android asks."
        }
    }

    private fun telecom(): android.telecom.TelecomManager =
        context.getSystemService(android.telecom.TelecomManager::class.java)

    private fun phoneAccountForSlot(slot: Int): android.telecom.PhoneAccountHandle? = runCatching {
        val telephony = context.getSystemService(android.telephony.TelephonyManager::class.java) ?: return null
        val subscriptions = context.getSystemService(android.telephony.SubscriptionManager::class.java) ?: return null
        telecom().callCapablePhoneAccounts.firstOrNull { handle ->
            runCatching {
                val subscriptionId = telephony.getSubscriptionId(handle)
                subscriptions.getActiveSubscriptionInfo(subscriptionId)?.simSlotIndex == slot
            }.getOrDefault(false)
        }
    }.getOrNull()
}
