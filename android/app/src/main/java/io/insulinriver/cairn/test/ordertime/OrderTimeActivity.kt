package io.insulinriver.cairn.test.ordertime

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.time.Instant

object OrderTimeEntry {
    fun open(context: android.content.Context) {
        context.startActivity(Intent(context, OrderTimeActivity::class.java))
    }
}

class OrderTimeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mealId = intent?.getStringExtra(EXTRA_MEAL)
        setContent { OrderTimeHost(mealId) }
    }

    companion object {
        const val EXTRA_MEAL = "order_time_meal"
    }
}

private enum class Route { DISCLOSURE, FOOD, SKETCH, ON, OFF, MEAL, COUNT, GRAMS, MISSING, FIX }

@Composable
private fun OrderTimeHost(mealId: String?) {
    val context = LocalContext.current
    val prefs = remember { DeviceOrderPrefs(context) }
    val catalog = remember { OrderTimeCatalogs.load(context) }
    var route by remember {
        mutableStateOf(
            when {
                mealId != null -> Route.MEAL
                prefs.disclosureAccepted() -> Route.FOOD
                else -> Route.DISCLOSURE
            },
        )
    }
    var apps by remember {
        mutableStateOf(OrderTimeAllowList.apps.associate { it.packageName to prefs.appEnabled(it.packageName) })
    }
    var activeId by remember { mutableStateOf(mealId) }
    var itemIndex by remember { mutableStateOf(0) }
    var debug by remember { mutableStateOf(prefs.debugCapture()) }

    fun engine() = OrderTimeEngine(
        clock = { Instant.now() },
        catalog = catalog,
        initial = OrderTimeFileStore(context).load(),
        readerEnabled = prefs.readerEnabled(),
    )
    fun persist(engine: OrderTimeEngine) = OrderTimeFileStore(context).save(engine.meals())
    fun meal(): OrderMeal? = activeId?.let { id -> OrderTimeFileStore(context).load().firstOrNull { it.id == id } }

    when (route) {
        Route.DISCLOSURE -> OrderTimeDisclosure(
            onTurnOn = {
                prefs.setDisclosureAccepted(true)
                route = Route.FOOD
            },
            onNotNow = { route = Route.OFF },
        )
        Route.OFF -> OrderTimeOff(onTurnOn = { route = Route.DISCLOSURE })
        Route.FOOD -> OrderTimeFoodApps(
            enabled = apps,
            onToggle = { pkg, on ->
                prefs.setAppEnabled(pkg, on)
                apps = apps + (pkg to on)
            },
            onDone = { route = Route.SKETCH },
            debug = debug,
            onDebug = { on ->
                debug = on
                prefs.setDebugCapture(on)
                if (on) OrderTimeAccessibilityService.saveThisScreen()
            },
        )
        Route.SKETCH -> OrderTimeSketch(onFind = {
            if (prefs.disclosureAccepted()) {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                route = Route.ON
            }
        })
        Route.ON -> OrderTimeOn()
        Route.MEAL -> MealRoute(meal(), onEat = { current ->
            val engine = engine()
            val result = engine.apply(MealEvent.EATING_NOW, current.id)
            persist(engine)
            itemIndex = 0
            route = if (result.carbPrompt) Route.COUNT else Route.MEAL
        })
        Route.COUNT -> {
            val current = meal()
            val item = current?.items?.getOrNull(itemIndex)
            if (current == null || item == null) {
                route = Route.MEAL
            } else {
                OrderTimeHowMany(item.qty) { count ->
                    val engine = engine()
                    engine.apply(MealEvent.SHARE_ANSWERED, current.id, EventDetail(index = itemIndex, count = count))
                    persist(engine)
                    if (itemIndex + 1 < current.items.size) {
                        itemIndex += 1
                    } else {
                        val fresh = engine.meals().first { it.id == current.id }
                        val quote = OrderTimeGrams.quote(catalog, fresh.chainId, fresh.displayName, fresh.items, fresh.claimed)
                        route = when {
                            fresh.claimed.all { it == 0 } -> Route.MEAL
                            !quote.complete || quote.grams == null -> Route.MISSING
                            else -> Route.GRAMS
                        }
                    }
                }
            }
        }
        Route.GRAMS -> {
            val current = meal()
            val quote = current?.let { OrderTimeGrams.quote(catalog, it.chainId, it.displayName, it.items, it.claimed) }
            if (current == null || quote?.grams == null) {
                route = Route.MISSING
            } else {
                OrderTimeGrams(
                    count = current.claimed.filter { it > 0 }.sum(),
                    grams = quote.grams.toInt(),
                    provenance = quote.provenance ?: OrderTimeCopy.provenance(current.displayName),
                    onLooks = {
                        val engine = engine()
                        val result = engine.apply(MealEvent.LOOKS_RIGHT, current.id)
                        persist(engine)
                        if (result.alert != null) OrderTimeNotifier.changed(context, result.meal ?: current)
                        route = if (result.noOfficial) Route.MISSING else Route.MEAL
                    },
                    onFix = { route = Route.FIX },
                )
            }
        }
        Route.MISSING -> OrderTimeNoOfficial(meal()?.claimed?.filter { it > 0 }?.sum())
        Route.FIX -> {
            val current = meal()
            val item = current?.items?.getOrNull(itemIndex)
            if (current == null || item == null) {
                route = Route.MEAL
            } else {
                OrderTimeFix(
                    name = item.name,
                    count = current.claimed.getOrElse(itemIndex) { 0 }.coerceAtLeast(0),
                    max = item.qty,
                    menu = OrderTimeGrams.menuNames(catalog, current.chainId).take(8),
                    menuLabel = OrderTimeCopy.menuLine(current.displayName),
                    onCount = { count ->
                        val engine = engine()
                        engine.revise(current.id, itemIndex, count = count)
                        persist(engine)
                    },
                    onNotMine = {
                        val engine = engine()
                        engine.revise(current.id, itemIndex, count = 0)
                        persist(engine)
                    },
                    onSwap = { name ->
                        val engine = engine()
                        engine.revise(current.id, itemIndex, name = name)
                        persist(engine)
                        route = Route.GRAMS
                    },
                )
            }
        }
    }
}

@Composable
private fun MealRoute(current: OrderMeal?, onEat: (OrderMeal) -> Unit) {
    when {
        current == null -> OrderTimeNote(OrderTimeCopy.FOOD_APPS, OrderTimeCopy.ASK_LATER)
        current.alert != null -> OrderTimeNote("Order changed", current.alert)
        current.phase == OrderPhase.CONFIRMED -> OrderTimeNote(
            OrderTimeCopy.SAVED_HERE,
            current.provenance ?: OrderTimeCopy.WILL_NOT_SEND,
        )
        current.phase == OrderPhase.EXPIRED || current.phase == OrderPhase.CANCELLED ->
            OrderTimePendingMeal(current, canEat = false)
        else -> OrderTimePendingMeal(current, onEat = { onEat(current) })
    }
}
