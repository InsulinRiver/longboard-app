package io.insulinriver.cairn.test.store

import android.content.Context
import io.insulinriver.cairn.test.notify.MealNotifier
import io.insulinriver.cairn.test.shadow.eraseTree

/** Removes Cairn's data on this phone: database, preferences, cache, files, and logs. */
fun eraseCairn(context: Context) {
    val app = context.applicationContext
    MealNotifier.cancelAll(app)
    io.insulinriver.cairn.test.ordertime.OrderTimeFiles.erase(app)
    val store = CredentialStore(app)
    store.clear()
    store.clearGmail()
    store.clearAapsPackage()
    val roots = listOfNotNull(
        app.dataDir,
        app.externalCacheDir,
        app.getExternalFilesDir(null),
        app.filesDir,
        app.cacheDir,
        app.codeCacheDir,
    )
    eraseTree(roots)
    app.cacheDir.deleteRecursively()
    app.codeCacheDir.deleteRecursively()
}
