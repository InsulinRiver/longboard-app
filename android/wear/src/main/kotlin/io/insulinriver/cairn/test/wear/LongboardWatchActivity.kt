package io.insulinriver.cairn.test.wear

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import io.insulinriver.cairn.test.watchcore.slotCopy

/**
 * Minimal read-only Wear OS launcher screen so Longboard appears in the watch app list,
 * shows the latest forwarded glucose/IOB status, and triggers a Data Layer sync on open.
 */
class LongboardWatchActivity : Activity() {
    private lateinit var heroView: TextView
    private lateinit var detailView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(24, 24, 24, 24)
        }
        val titleView = TextView(this).apply {
            text = getString(R.string.wear_name)
            setTextColor(Color.parseColor("#F8EAB0"))
            textSize = 14f
            gravity = Gravity.CENTER
        }
        heroView = TextView(this).apply {
            setTextColor(Color.parseColor("#3EE8C8"))
            textSize = 36f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        detailView = TextView(this).apply {
            setTextColor(Color.parseColor("#F8EAB0"))
            textSize = 13f
            gravity = Gravity.CENTER
        }
        root.addView(titleView)
        root.addView(heroView)
        root.addView(detailView)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        render()
        LongboardStore.syncFromDataLayer(this) {
            runOnUiThread { render() }
        }
    }

    private fun render() {
        val now = System.currentTimeMillis()
        val packet = LongboardStore.current(this)
        val copy = slotCopy(packet, now, phoneNode = true)
        val glucose = copy.getValue("glucose").text
        val iob = copy.getValue("iob").text
        heroView.text = glucose
        detailView.text = if (packet == null) {
            "Waiting for phone · IOB $iob"
        } else {
            val ageMin = packet.readingDateMillis?.let { ((now - it) / 60_000L).coerceAtLeast(0L) }
            val age = if (ageMin != null) "${ageMin}m ago" else "synced"
            "mg/dL · $age · IOB $iob"
        }
    }
}
