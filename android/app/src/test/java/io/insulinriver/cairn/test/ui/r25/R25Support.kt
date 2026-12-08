package io.insulinriver.cairn.test.ui.r25

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.compose.ui.graphics.Color
import java.io.File
import kotlin.math.abs

internal fun moduleDir(): File {
    var dir = File(".").absoluteFile
    while (true) {
        if (File(dir, "src/main/AndroidManifest.xml").isFile && File(dir, "build.gradle.kts").isFile) return dir
        if (File(dir, "android/app/src/main/AndroidManifest.xml").isFile) return File(dir, "android/app")
        dir = dir.parentFile ?: error("android module not found from ${File(".").absolutePath}")
    }
}

internal fun mainFile(relative: String): File = File(moduleDir(), relative)

/** Push a simulated status bar and cutout into every view, including Compose. */
internal fun dispatchStatusBar(activity: Activity, statusPx: Int, navPx: Int = 48) {
    val insets = WindowInsets.Builder()
        .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, statusPx, 0, 0))
        .setInsets(WindowInsets.Type.displayCutout(), Insets.of(0, statusPx, 0, 0))
        .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navPx))
        .build()
    fun walk(view: View) {
        view.dispatchApplyWindowInsets(WindowInsets(insets))
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) walk(view.getChildAt(index))
        }
    }
    walk(activity.window.decorView)
    activity.window.decorView.requestLayout()
}

internal fun drawDecor(activity: Activity): Bitmap {
    val metrics = activity.resources.displayMetrics
    val width = metrics.widthPixels.coerceAtLeast(1)
    val height = metrics.heightPixels.coerceAtLeast(1)
    val view = activity.window.decorView
    view.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
    )
    view.layout(0, 0, width, height)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bitmap))
    return bitmap
}

internal fun near(pixel: Int, color: Color, tolerance: Int = 18): Boolean {
    val red = android.graphics.Color.red(pixel)
    val green = android.graphics.Color.green(pixel)
    val blue = android.graphics.Color.blue(pixel)
    val expectedRed = (color.red * 255f).toInt()
    val expectedGreen = (color.green * 255f).toInt()
    val expectedBlue = (color.blue * 255f).toInt()
    return abs(red - expectedRed) + abs(green - expectedGreen) + abs(blue - expectedBlue) <= tolerance
}

internal fun hex(pixel: Int): String = "#%06X".format(pixel and 0xFFFFFF)
