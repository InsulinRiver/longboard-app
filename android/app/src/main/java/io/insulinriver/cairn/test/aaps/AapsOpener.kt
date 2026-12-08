package io.insulinriver.cairn.test.aaps

import android.content.Context
import android.content.Intent
import io.insulinriver.cairn.test.model.STOCK_AAPS_PACKAGE
import io.insulinriver.cairn.test.model.aapsLaunch
import io.insulinriver.cairn.test.model.isLauncherClassName
import io.insulinriver.cairn.test.model.isLaunchablePackageName
import io.insulinriver.cairn.test.store.CredentialStore

data class LauncherChoice(val label: String, val packageName: String)

/**
 * Home-screen apps this phone will let us see.
 * Visibility comes from the MAIN / LAUNCHER query in the manifest, not from a
 * blanket package-list permission. Our own app is left off the list.
 */
fun listLauncherChoices(context: Context): List<LauncherChoice> {
    val pm = context.packageManager
    val probe = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val found = LinkedHashMap<String, String>()
    for (info in pm.queryIntentActivities(probe, 0)) {
        val pkg = info.activityInfo?.packageName ?: continue
        if (pkg == context.packageName || pkg in found || !isLaunchablePackageName(pkg)) continue
        val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }.take(80)
        found[pkg] = label
    }
    return found.map { (pkg, label) -> LauncherChoice(label, pkg) }
        .sortedBy { it.label.lowercase() }
}

/**
 * Opens one app on its launcher screen.
 * The activity class is whatever this phone reports for MAIN / LAUNCHER.
 * A launcher activity usually has no DEFAULT category, so the ordinary
 * resolve call says "not found" even when the app is installed. Nothing is
 * attached to the intent: no extras, no data URI, no broadcast.
 */
/** MAIN/LAUNCHER intent for the saved or stock AAPS app. No extras, no data, no broadcast. */
fun aapsLaunchIntent(context: Context, packageName: String? = null): Intent? {
    val chosen = packageName ?: CredentialStore(context).aapsPackage() ?: STOCK_AAPS_PACKAGE
    val spec = aapsLaunch(chosen) ?: return null
    val probe = Intent(spec.action)
    for (category in spec.categories) probe.addCategory(category)
    probe.setPackage(spec.packageName)
    val activity = context.packageManager.queryIntentActivities(probe, 0)
        .firstOrNull()?.activityInfo ?: return null
    if (activity.packageName != spec.packageName) return null
    val className = activity.name ?: return null
    if (!isLauncherClassName(className)) return null
    val intent = Intent(spec.action)
    for (category in spec.categories) intent.addCategory(category)
    intent.setPackage(spec.packageName)
    intent.setClassName(activity.packageName, className)
    return intent
}

fun openAaps(context: Context, packageName: String): Boolean {
    val intent = aapsLaunchIntent(context, packageName) ?: return false
    context.startActivity(intent)
    return true
}

/** Saved choice, or the stock AAPS id when the user has not picked one. */
fun openSavedAaps(context: Context): Boolean {
    val chosen = CredentialStore(context).aapsPackage()
    return openAaps(context, chosen ?: STOCK_AAPS_PACKAGE)
}

fun aapsOpenMessage(opened: Boolean): String =
    if (opened) "Opened AAPS." else "Couldn't open AAPS. Pick the app in Settings."
