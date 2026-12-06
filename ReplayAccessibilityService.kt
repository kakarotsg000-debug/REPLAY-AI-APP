package com.example.control

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.Locale

class ReplayAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instanceRef = WeakReference(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Replay AI never silently monitors or logs user keystrokes or app content.
    }

    override fun onInterrupt() {
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        _isConnected.value = false
    }

    companion object {
        private var instanceRef: WeakReference<ReplayAccessibilityService>? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun isServiceEnabled(context: Context): Boolean {
            if (_isConnected.value && instanceRef?.get() != null) return true
            val expected = ComponentName(context, ReplayAccessibilityService::class.java).flattenToString()
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun performGlobalUserAction(actionName: String): ControlExecutionResult {
            val service = instanceRef?.get()
                ?: return ControlExecutionResult(
                    false,
                    "Replay Accessibility Service is not enabled. Enable it in Android Accessibility Settings to execute system navigation actions."
                )

            val normalized = actionName.trim().lowercase(Locale.US)
            val (globalAction, label) = when {
                "home" in normalized -> GLOBAL_ACTION_HOME to "Home screen"
                "back" in normalized -> GLOBAL_ACTION_BACK to "Back navigation"
                "recent" in normalized || "switch" in normalized -> GLOBAL_ACTION_RECENTS to "Recent apps"
                "notification" in normalized -> GLOBAL_ACTION_NOTIFICATIONS to "Notification shade"
                "quick" in normalized -> GLOBAL_ACTION_QUICK_SETTINGS to "Quick Settings"
                else -> return ControlExecutionResult(false, "Unsupported accessibility action '$actionName'.")
            }

            val ok = service.performGlobalAction(globalAction)
            return if (ok) {
                ControlExecutionResult(true, "Executed $label.")
            } else {
                ControlExecutionResult(false, "Android rejected $label action.")
            }
        }
    }
}
