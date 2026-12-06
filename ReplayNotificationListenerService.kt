package com.example.control

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.example.data.CapturedNotification
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

class ReplayNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        refreshActiveNotifications()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null || sbn.packageName == packageName) return
        val captured = sbn.toCapturedNotification(this) ?: return
        val updated = (listOf(captured) + _notifications.value)
            .distinctBy { it.id }
            .take(30)
        _notifications.value = updated
        _incomingEvents.tryEmit(captured)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null) return
        _notifications.value = _notifications.value.filterNot { it.id == sbn.key }
    }

    private fun refreshActiveNotifications() {
        try {
            val active = activeNotifications ?: return
            _notifications.value = active
                .filter { it.packageName != packageName }
                .mapNotNull { it.toCapturedNotification(this) }
                .sortedByDescending { it.timestampMillis }
                .take(30)
        } catch (_: Exception) {
        }
    }

    companion object {
        private val _notifications = MutableStateFlow<List<CapturedNotification>>(emptyList())
        val notifications: StateFlow<List<CapturedNotification>> = _notifications.asStateFlow()

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val _incomingEvents = MutableSharedFlow<CapturedNotification>(extraBufferCapacity = 8)
        val incomingEvents: SharedFlow<CapturedNotification> = _incomingEvents.asSharedFlow()

        fun isPermissionGranted(context: Context): Boolean {
            return NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        }

        fun clearCaptured() {
            _notifications.value = emptyList()
        }
    }
}

private fun StatusBarNotification.toCapturedNotification(context: Context): CapturedNotification? {
    val extras = notification.extras ?: return null
    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
    val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
    if (title.isBlank() && text.isBlank()) return null
    val appLabel = try {
        val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(appInfo).toString()
    } catch (_: Exception) {
        packageName
    }
    return CapturedNotification(
        id = key,
        appName = appLabel,
        packageName = packageName,
        title = title.ifBlank { appLabel },
        text = text,
        timestampMillis = postTime
    )
}
