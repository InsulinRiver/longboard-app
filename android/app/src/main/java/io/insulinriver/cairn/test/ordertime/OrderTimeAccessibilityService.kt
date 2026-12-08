package io.insulinriver.cairn.test.ordertime

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Reads item names on an allow-listed confirmation screen. It does not tap,
 * type, scroll, or move through any other app.
 */
class OrderTimeAccessibilityService : AccessibilityService() {
    private var lastMissAt: Long = 0L

    override fun onServiceConnected() {
        running = this
    }

    override fun onDestroy() {
        if (running === this) running = null
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            type != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        ) return
        val pkg = event.packageName?.toString() ?: return
        if (!OrderTimeGate.allow(pkg, DeviceOrderPrefs(this))) return
        val root = rootInActiveWindow ?: return
        try {
            if (root.packageName?.toString() != pkg) return
            val tree = OrderTimeNodes.read(root)
            val parsed = OrderTimeParser.parse(tree)
            if (parsed.kind == ParseKind.UNREADABLE) {
                val now = System.currentTimeMillis()
                if (now - lastMissAt > 60_000L) {
                    lastMissAt = now
                    OrderTimeNotifier.missed(this)
                }
                return
            }
            if (parsed.kind == ParseKind.CONFIRMATION) {
                OrderTimeRuntime.onTree(this, pkg, tree)
            }
        } catch (_: Exception) {
            // Fail closed. An unreadable tree stages nothing.
        } finally {
            root.recycle()
        }
    }

    fun captureActive(): Boolean {
        val prefs = DeviceOrderPrefs(this)
        if (!prefs.debugCapture()) return false
        val root = rootInActiveWindow ?: return false
        try {
            val pkg = root.packageName?.toString() ?: return false
            if (OrderTimeAllowList.byPackage(pkg) == null) return false
            val tree = OrderTimeNodes.read(root)
            OrderTimeRuntime.saveThisScreen(this, pkg, root.className?.toString().orEmpty(), "save", tree)
            return true
        } finally {
            root.recycle()
        }
    }

    companion object {
        @Volatile
        var running: OrderTimeAccessibilityService? = null

        fun saveThisScreen(): Boolean {
            val service = running ?: return false
            return service.captureActive()
        }
    }
}
