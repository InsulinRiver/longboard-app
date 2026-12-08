package io.insulinriver.cairn.test.ordertime

/**
 * US restaurant apps Longboard may read. Per-app switches still default off.
 * com.mcdonalds.mobileapp is a different listing and is not allowed.
 */
data class FoodApp(
    val displayName: String,
    val packageName: String,
    val chainId: String,
    val initial: String,
)

object OrderTimeAllowList {
    const val EXCLUDED_GLOBAL_OFFERS = "com.mcdonalds.mobileapp"

    val apps: List<FoodApp> = listOf(
        FoodApp("McDonald's", "com.mcdonalds.app", "mcdonalds", "M"),
        FoodApp("Wendy's", "com.wendys.nutritiontool", "wendys", "W"),
        FoodApp("Sonic", "com.sonic.sonicdrivein", "sonic", "S"),
        FoodApp("Chick-fil-A", "com.chickfila.cfaflagship", "chick_fil_a", "C"),
    )

    fun byPackage(packageName: String): FoodApp? = apps.firstOrNull { it.packageName == packageName }

    fun packages(): List<String> = apps.map { it.packageName }
}
