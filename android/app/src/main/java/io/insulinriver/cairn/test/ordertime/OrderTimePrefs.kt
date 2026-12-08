package io.insulinriver.cairn.test.ordertime

import android.content.Context

interface OrderTimePrefs {
    fun disclosureAccepted(): Boolean
    fun setDisclosureAccepted(accepted: Boolean)
    fun appEnabled(packageName: String): Boolean
    fun setAppEnabled(packageName: String, enabled: Boolean)
    fun readerEnabled(): Boolean
    fun setReaderEnabled(enabled: Boolean)
    fun debugCapture(): Boolean
    fun setDebugCapture(enabled: Boolean)

    companion object {
        const val FILE = "longboard_order_time"
    }
}

class MemoryOrderPrefs : OrderTimePrefs {
    var disclosure: Boolean = false
    var reader: Boolean = true
    var debug: Boolean = false
    val apps = linkedMapOf<String, Boolean>()

    override fun disclosureAccepted(): Boolean = disclosure
    override fun setDisclosureAccepted(accepted: Boolean) { disclosure = accepted }
    override fun appEnabled(packageName: String): Boolean = apps[packageName] == true
    override fun setAppEnabled(packageName: String, enabled: Boolean) { apps[packageName] = enabled }
    override fun readerEnabled(): Boolean = reader
    override fun setReaderEnabled(enabled: Boolean) { reader = enabled }
    override fun debugCapture(): Boolean = debug
    override fun setDebugCapture(enabled: Boolean) { debug = enabled }
}

class DeviceOrderPrefs(context: Context) : OrderTimePrefs {
    private val prefs = context.applicationContext.getSharedPreferences(OrderTimePrefs.FILE, Context.MODE_PRIVATE)

    override fun disclosureAccepted(): Boolean = prefs.getBoolean("disclosure", false)
    override fun setDisclosureAccepted(accepted: Boolean) { prefs.edit().putBoolean("disclosure", accepted).apply() }
    override fun appEnabled(packageName: String): Boolean = prefs.getBoolean(appKey(packageName), false)
    override fun setAppEnabled(packageName: String, enabled: Boolean) { prefs.edit().putBoolean(appKey(packageName), enabled).apply() }
    override fun readerEnabled(): Boolean = prefs.getBoolean("reader", true)
    override fun setReaderEnabled(enabled: Boolean) { prefs.edit().putBoolean("reader", enabled).apply() }
    override fun debugCapture(): Boolean = prefs.getBoolean("debug_capture", false)
    override fun setDebugCapture(enabled: Boolean) { prefs.edit().putBoolean("debug_capture", enabled).apply() }

    private fun appKey(packageName: String) = "app.$packageName"
}

object OrderTimeGate {
    fun allow(packageName: String, prefs: OrderTimePrefs): Boolean {
        if (OrderTimeAllowList.byPackage(packageName) == null) return false
        if (!prefs.disclosureAccepted()) return false
        if (!prefs.appEnabled(packageName)) return false
        if (!prefs.readerEnabled()) return false
        return true
    }
}

/** Disclosure, food apps, then the settings sketch. Not now does not enable anything. */
class OrderTimeSetup {
    var disclosureAccepted: Boolean = false
    var settingsOpened: Boolean = false
    var step: String = "disclosure"

    fun notNow() {
        step = "off"
    }

    fun turnOnFromOff() {
        step = "disclosure"
    }

    fun turnOn() {
        disclosureAccepted = true
        step = "food_apps"
    }

    fun doneFoodApps() {
        if (disclosureAccepted) step = "sketch"
    }

    fun openSettings(): Boolean {
        if (!disclosureAccepted) return false
        settingsOpened = true
        return true
    }
}
