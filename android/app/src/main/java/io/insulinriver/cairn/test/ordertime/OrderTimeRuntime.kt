package io.insulinriver.cairn.test.ordertime

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import io.insulinriver.cairn.test.shadow.OfficialCatalog
import io.insulinriver.cairn.test.shadow.loadBundledCatalog
import io.insulinriver.cairn.test.shadow.parseOfficialCatalog
import java.io.File
import java.time.Instant

object OrderTimeNodes {
    fun read(node: AccessibilityNodeInfo): OrderNode {
        val children = ArrayList<OrderNode>()
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            try {
                children += read(child)
            } finally {
                child.recycle()
            }
        }
        return OrderNode(
            className = node.className?.toString().orEmpty(),
            viewId = node.viewIdResourceName.orEmpty(),
            text = node.text?.toString().orEmpty(),
            contentDescription = node.contentDescription?.toString().orEmpty(),
            isPassword = node.isPassword,
            inputType = node.inputType,
            clickable = node.isClickable,
            editable = node.isEditable,
            children = children,
        )
    }
}

object OrderTimeCatalogs {
    fun load(context: Context): OfficialCatalog {
        val fromAssets = try {
            context.assets.open("nutrition/official/catalog.json").bufferedReader().use { parseOfficialCatalog(it.readText()) }
        } catch (_: Exception) {
            null
        }
        return fromAssets ?: loadBundledCatalog() ?: OfficialCatalog("", "", emptyList(), emptyList())
    }
}

object OrderTimeRuntime {
    fun onTree(context: Context, packageName: String, tree: OrderNode, now: Instant = Instant.now()) {
        val parsed = OrderTimeParser.parse(tree)
        when (parsed.kind) {
            ParseKind.PASSWORD, ParseKind.PAYMENT -> return
            ParseKind.UNREADABLE -> {
                OrderTimeNotifier.missed(context)
                return
            }
            ParseKind.CONFIRMATION -> place(context, packageName, parsed, now)
        }
    }

    fun saveThisScreen(context: Context, packageName: String, activity: String, eventType: String, tree: OrderNode, now: Instant = Instant.now()): File? {
        val prefs = DeviceOrderPrefs(context)
        if (!prefs.debugCapture()) return null
        if (OrderTimeAllowList.byPackage(packageName) == null) return null
        val body = OrderTimeCapture.document(packageName, activity, eventType, now, tree)
        return OrderTimeCapture.write(File(context.filesDir, "ordertime-captures"), true, body, now)
    }

    private fun place(context: Context, packageName: String, parsed: ParseResult, now: Instant) {
        val app = OrderTimeAllowList.byPackage(packageName) ?: return
        val order = ParsedOrder(
            packageName = packageName,
            chainId = app.chainId,
            displayName = app.displayName,
            orderId = parsed.orderId,
            orderTime = parsed.orderTime ?: now,
            items = parsed.items,
            label = OrderTimeParser.LABEL,
        )
        val store = OrderTimeFileStore(context)
        val prefs = DeviceOrderPrefs(context)
        val engine = OrderTimeEngine(
            clock = { now },
            catalog = OrderTimeCatalogs.load(context),
            initial = store.load(),
            readerEnabled = prefs.readerEnabled(),
        )
        val result = engine.apply(MealEvent.ORDER_PLACED, detail = EventDetail(order = order))
        store.save(engine.meals())
        val meal = result.meal
        if (result.stagedNew && meal != null) OrderTimeNotifier.headsUp(context, meal)
    }
}
