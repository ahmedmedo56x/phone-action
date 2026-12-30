package me.phone.action.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NotificationSummary(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postTime: Long
)

/**
 * In-memory store of recent notifications, kept only while the app process runs.
 * Nothing is persisted or uploaded automatically.
 */
object NotificationInbox {
    private const val MAX_ITEMS = 50

    private val _items = MutableStateFlow<List<NotificationSummary>>(emptyList())
    val items: StateFlow<List<NotificationSummary>> = _items.asStateFlow()

    internal fun upsert(item: NotificationSummary) {
        _items.value = (listOf(item) + _items.value.filterNot { it.key == item.key }).take(MAX_ITEMS)
    }

    internal fun remove(key: String) {
        _items.value = _items.value.filterNot { it.key == key }
    }

    internal fun clear() {
        _items.value = emptyList()
    }
}

class PhoneActionNotificationService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        refreshSnapshot()
    }

    override fun onListenerDisconnected() {
        NotificationInbox.clear()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        NotificationInbox.clear()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val key = sbn.key ?: "${sbn.packageName}:${sbn.id}"
        NotificationInbox.upsert(
            NotificationSummary(
                key = key,
                packageName = sbn.packageName.orEmpty(),
                title = title,
                text = text,
                postTime = sbn.postTime
            )
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.key?.let { NotificationInbox.remove(it) }
    }

    private fun refreshSnapshot() {
        val active = activeNotifications.orEmpty()
        val mapped = active.map { sbn ->
            val extras = sbn.notification?.extras
            NotificationSummary(
                key = sbn.key ?: "${sbn.packageName}:${sbn.id}",
                packageName = sbn.packageName.orEmpty(),
                title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                postTime = sbn.postTime
            )
        }.sortedByDescending { it.postTime }.take(MAX_ITEMS)
        // Populate in sorted order (oldest first so newest ends at the front).
        NotificationInbox.clear()
        mapped.asReversed().forEach { NotificationInbox.upsert(it) }
    }

    companion object {
        private const val MAX_ITEMS = 50

        fun isAccessGranted(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            if (flat.isNullOrBlank()) return false
            val expected = ComponentName(context, PhoneActionNotificationService::class.java).flattenToString()
            return flat.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun settingsIntent(): android.content.Intent =
            android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
