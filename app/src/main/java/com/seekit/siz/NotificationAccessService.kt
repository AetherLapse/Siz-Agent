package com.seekit.siz

import android.app.KeyguardManager
import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

data class NotificationPreview(val key: String, val app: String, val sender: String, val text: String)

/** No disk cache. Read current notifications only on an explicit user request. */
class NotificationAccessService : NotificationListenerService() {
    override fun onListenerConnected() { instance = this }
    override fun onListenerDisconnected() { if (instance === this) instance = null }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    private fun unlocked() = !getSystemService(KeyguardManager::class.java).isDeviceLocked

    fun previews(): List<NotificationPreview> {
        check(unlocked()) { "Unlock your phone to access notifications." }
        return activeNotifications.orEmpty().sortedByDescending { it.postTime }
            .mapNotNull(::preview).take(20)
    }

    private fun preview(sbn: StatusBarNotification): NotificationPreview? {
        val n = sbn.notification
        if (sbn.packageName == packageName || sbn.isOngoing ||
            n.visibility == Notification.VISIBILITY_SECRET ||
            n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().take(160)
        val text = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().take(800)
        if (title.isBlank() && text.isBlank()) return null
        if (SensitiveText.isSensitive("$title $text")) return null
        val app = runCatching { packageManager.getApplicationLabel(
            packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        return NotificationPreview(sbn.key, app, title, text)
    }

    /** Returns a closure bound to the exact preview. It revalidates before sending. */
    fun prepareReply(sender: String, message: String): Pair<NotificationPreview, () -> String> {
        require(message.isNotBlank() && message.length <= 2000) { "Reply must be 1–2000 characters." }
        val matches = previews().filter { it.sender.equals(sender, true) }
        require(matches.size == 1) {
            if (matches.isEmpty()) "No notification with that exact sender. Include the full notification title."
            else "Several notifications match. Open the conversation to choose safely."
        }
        val selected = matches.single()
        require(replyAction(activeNotifications.orEmpty().first { it.key == selected.key }) != null) {
            "This notification does not offer direct reply."
        }
        return selected to {
            check(unlocked()) { "Unlock your phone before replying." }
            val current = activeNotifications.orEmpty().firstOrNull { it.key == selected.key }
                ?: error("That notification is no longer available.")
            check(preview(current) == selected) { "The conversation changed. Ask again to review the latest message." }
            val action = replyAction(current) ?: error("Reply is no longer available.")
            val inputs = action.remoteInputs.orEmpty().filter { it.allowFreeFormInput }.toTypedArray()
            check(inputs.size == 1) { "This reply form is not supported." }
            val intent = Intent()
            RemoteInput.addResultsToIntent(inputs, intent, Bundle().apply { putCharSequence(inputs.single().resultKey, message) })
            action.actionIntent.send(this, 0, intent)
            "Reply handed to ${selected.app}. Delivery is not yet verified."
        }
    }

    private fun replyAction(sbn: StatusBarNotification): Notification.Action? =
        sbn.notification.actions?.firstOrNull { action ->
            action.actionIntent != null && action.remoteInputs?.count { it.allowFreeFormInput } == 1
        }

    companion object {
        @Volatile var instance: NotificationAccessService? = null
            private set
    }
}
