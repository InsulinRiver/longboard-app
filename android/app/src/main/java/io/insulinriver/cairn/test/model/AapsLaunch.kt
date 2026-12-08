package io.insulinriver.cairn.test.model

/** Stock AAPS application id. Custom-built ids are not guessed. */
const val STOCK_AAPS_PACKAGE = "info.nightscout.androidaps"

/**
 * The only handoff this app builds: open stock AAPS on its main screen.
 * There is no extras map and no data URI on purpose.
 */
data class LaunchSpec(
    val action: String,
    val categories: Set<String>,
    val packageName: String,
)

private val PACKAGE_NAME = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")

/** A package id we are willing to store and later open. No path, query, or spaces. */
fun isLaunchablePackageName(name: String): Boolean =
    name.length in 3..200 && PACKAGE_NAME.matches(name)

/** The class name returned for a launcher activity. Not a path and not a deep link. */
fun isLauncherClassName(name: String): Boolean =
    name.length in 1..300 && name.none { it.isWhitespace() || it == '/' || it == '?' || it == '#' || it == '\\' }

/**
 * MAIN / LAUNCHER for one package. There is no extras map and no data URI.
 * A name that is not a package id is refused, so a typed string cannot change the shape.
 */
fun aapsLaunch(packageName: String): LaunchSpec? {
    if (!isLaunchablePackageName(packageName)) return null
    return LaunchSpec(
        action = "android.intent.action.MAIN",
        categories = setOf("android.intent.category.LAUNCHER"),
        packageName = packageName,
    )
}

fun stockAapsLaunch(): LaunchSpec = aapsLaunch(STOCK_AAPS_PACKAGE)!!

/** Shown in Settings. A saved id is the package the user picked. Null means the stock app. */
fun describeAapsChoice(packageName: String?): String =
    if (packageName == null || packageName == STOCK_AAPS_PACKAGE) "Standard AAPS" else packageName
