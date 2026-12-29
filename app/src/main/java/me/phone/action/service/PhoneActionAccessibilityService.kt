package me.phone.action.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * User-authorized accessibility service.
 * Purpose:
 *  - Perform global Back / Home actions requested by the user.
 *  - Read visible text of the current screen on explicit user request (Screen Assistant).
 * Restrictions:
 *  - Never clicks, types, or automates apps without user initiation (performs NO click/type gestures at all).
 *  - Excludes password fields and sensitive input hints.
 */
class PhoneActionAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _connected.value = true
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance == this) {
            instance = null
            _connected.value = false
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance == this) {
            instance = null
            _connected.value = false
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally passive: no background scraping. Only read on explicit request.
    }

    override fun onInterrupt() {
        // No-op
    }

    fun performBackOrHome(home: Boolean): Boolean {
        return try {
            performGlobalAction(if (home) GLOBAL_ACTION_HOME else GLOBAL_ACTION_BACK)
        } catch (e: Exception) {
            false
        }
    }

    data class ScreenSummary(
        val appPackage: String?,
        val lines: List<String>,
        val clickableLabels: List<String>,
        val sensitiveExcludedCount: Int,
        val capturedAt: Long = System.currentTimeMillis()
    ) {
        val plainText: String get() = lines.joinToString("\n")
        val isEmpty: Boolean get() = lines.isEmpty() && clickableLabels.isEmpty()
    }

    fun readCurrentScreen(maxItems: Int = 120): ScreenSummary? {
        val root = try {
            rootInActiveWindow
        } catch (e: Exception) {
            null
        } ?: return null

        val pkg = root.packageName?.toString()
        val lines = LinkedHashSet<String>()
        val clickables = LinkedHashSet<String>()
        var sensitiveExcluded = 0

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 30 || lines.size >= maxItems) return
            if (!node.isVisibleToUser) {
                node.recycle()
                return
            }

            val isPasswordField = node.isPassword
            val viewId = node.viewIdResourceName?.lowercase() ?: ""
            val sensitiveIdHint = listOf("password", "passcode", "pin", "otp", "cvv", "credit", "card_number", "iban")
                .any { viewId.contains(it) }

            val text = node.text?.toString()?.trim()
            val desc = node.contentDescription?.toString()?.trim()

            if (isPasswordField || sensitiveIdHint) {
                sensitiveExcluded++
                // Do not traverse children of sensitive containers
                node.recycle()
                return
            }

            if (!text.isNullOrBlank() && text.length <= 400) {
                lines.add(text)
            }
            if (!desc.isNullOrBlank() && desc != text && desc.length <= 200) {
                lines.add(desc)
            }
            if (node.isClickable && lines.size < maxItems) {
                val label = text ?: desc
                if (!label.isNullOrBlank()) clickables.add(label)
            }

            for (i in 0 until node.childCount) {
                val child = try { node.getChild(i) } catch (e: Exception) { null }
                traverse(child, depth + 1)
            }
            try { node.recycle() } catch (e: Exception) { }
        }

        traverse(root, 0)
        try { root.recycle() } catch (e: Exception) { }

        return ScreenSummary(
            appPackage = pkg,
            lines = lines.toList(),
            clickableLabels = clickables.toList().take(40),
            sensitiveExcludedCount = sensitiveExcluded
        )
    }

    companion object {
        @Volatile
        var instance: PhoneActionAccessibilityService? = null
            private set

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected
    }
}
