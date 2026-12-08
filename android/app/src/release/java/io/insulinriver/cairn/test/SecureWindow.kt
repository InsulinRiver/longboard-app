package io.insulinriver.cairn.test

import android.view.Window

/**
 * Screenshot blocking stays off during Play internal testing.
 * This matches debug: apply does nothing.
 */
object SecureWindow {
    fun apply(window: Window) = Unit
}
