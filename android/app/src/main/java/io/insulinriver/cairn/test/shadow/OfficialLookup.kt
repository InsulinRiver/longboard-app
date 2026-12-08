package io.insulinriver.cairn.test.shadow

import io.insulinriver.cairn.test.net.OfficialPageClient
import io.insulinriver.cairn.test.net.officialUrlAllowed
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.Locale

/**
 * Official carb lookup for a built-in miss. A number is kept only when the page
 * states Total Carbs and the page matches the item name. A miss, a timeout, or
 * an unreadable page counts nothing.
 */
data class OfficialHit(
    val carbsG: Double,
    val fiberG: Double?,
    val url: String,
    val retrieved: String,
    val source: String,
)

interface OfficialCache {
    fun get(chain: String, name: String): OfficialHit?
    fun put(chain: String, name: String, hit: OfficialHit)
}

class MemoryOfficialCache : OfficialCache {
    private val rows = linkedMapOf<String, OfficialHit>()
    override fun get(chain: String, name: String): OfficialHit? = rows[key(chain, name)]
    override fun put(chain: String, name: String, hit: OfficialHit) {
        rows[key(chain, name)] = hit
    }
    private fun key(chain: String, name: String) = chain + "\n" + name.trim().lowercase(Locale.US)
}

/** On-device cache. Each row stores the official URL and the retrieval date. */
class DeviceOfficialCache(private val file: File) : OfficialCache {
    override fun get(chain: String, name: String): OfficialHit? = read()[cacheKey(chain, name)]
    override fun put(chain: String, name: String, hit: OfficialHit) {
        val all = read()
        all[cacheKey(chain, name)] = hit
        val obj = JSONObject()
        all.forEach { (key, row) ->
            obj.put(
                key,
                JSONObject()
                    .put("carbs_g", row.carbsG)
                    .put("fiber_g", row.fiberG ?: JSONObject.NULL)
                    .put("url", row.url)
                    .put("retrieved", row.retrieved)
                    .put("source", row.source),
            )
        }
        file.parentFile?.mkdirs()
        file.writeText(obj.toString())
    }

    private fun read(): MutableMap<String, OfficialHit> {
        if (!file.isFile) return linkedMapOf()
        val text = try {
            file.readText()
        } catch (_: Exception) {
            return linkedMapOf()
        }
        val obj = try {
            JSONObject(text)
        } catch (_: Exception) {
            return linkedMapOf()
        }
        val out = linkedMapOf<String, OfficialHit>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val row = obj.optJSONObject(key) ?: continue
            val carbs = row.optDouble("carbs_g", Double.NaN)
            val url = row.optString("url", "")
            val retrieved = row.optString("retrieved", "")
            val source = row.optString("source", "")
            if (carbs.isNaN() || carbs < 0 || url.isBlank() || retrieved.isBlank() || source.isBlank()) continue
            if (!officialUrlAllowed(url)) continue
            val fiber = if (row.isNull("fiber_g")) null else row.optDouble("fiber_g").takeUnless { it.isNaN() }
            out[key] = OfficialHit(carbs, fiber, url, retrieved, source)
        }
        return out
    }
}

class OfficialLookup(
    private val client: OfficialPageClient,
    private val cache: OfficialCache = MemoryOfficialCache(),
    private val today: () -> String = { LocalDate.now().toString() },
    private val urlsFor: (String, String) -> List<String> = ::officialCandidateUrls,
) {
    fun lookup(chain: String, name: String): OfficialHit? {
        val trimmed = name.trim()
        if (chain.isBlank() || trimmed.isBlank()) return null
        cache.get(chain, trimmed)?.let { return it }
        for (url in urlsFor(chain, trimmed)) {
            if (!officialUrlAllowed(url)) continue
            val body = client.get(url) ?: continue
            val parsed = parseOfficialCarbs(body) ?: continue
            if (!pageMatchesName(body, url, trimmed)) continue
            val label = chainLabel(chain) ?: chain
            val retrieved = today()
            val source = "$label · $url · retrieved $retrieved"
            val hit = OfficialHit(parsed.first, parsed.second, url, retrieved, source)
            cache.put(chain, trimmed, hit)
            return hit
        }
        return null
    }
}

/** Fills built-in misses. An existing official row is never replaced. */
fun enrichOfficial(
    order: Order,
    nutrition: Map<String, OfficialFood>,
    itemMap: Map<Pair<String, String>, ItemMapRow>,
    modMap: Map<Pair<String, String>, ModifierMapRow>,
    lookup: OfficialLookup?,
): Triple<Map<String, OfficialFood>, Map<Pair<String, String>, ItemMapRow>, Map<Pair<String, String>, ModifierMapRow>> {
    if (lookup == null) return Triple(nutrition, itemMap, modMap)
    val foods = nutrition.toMutableMap()
    val items = itemMap.toMutableMap()
    val mods = modMap.toMutableMap()
    fun accept(name: String, role: String, intoItem: Boolean) {
        val hit = lookup.lookup(order.chain, name) ?: return
        val key = "live." + order.chain + "." + slugify(name)
        foods[key] = OfficialFood(key, hit.carbsG, hit.source, null, hit.url, hit.retrieved)
        if (intoItem) items[order.chain to name] = ItemMapRow(key, role, "needs_review")
        else mods[order.chain to name] = ModifierMapRow("known", key, "needs_review")
    }
    for (item in order.items) {
        val row = items[order.chain to item.name]
        val known = row != null && row.nutritionKey != "UNKNOWN" && row.nutritionKey != "FLAVOR_CHOICE" && row.nutritionKey in foods
        if (!known) accept(item.name, roleGuess(item.name), intoItem = true)
        for (modifier in item.modifiers) {
            val mrow = mods[order.chain to modifier.text]
            val mknown = mrow != null && mrow.cls == "known" && mrow.nutritionKey != null && mrow.nutritionKey in foods
            if (!mknown) accept(modifier.text, "addon", intoItem = false)
        }
    }
    return Triple(foods, items, mods)
}

/** A Total Carbs figure as written on an official page. No other number is used. */
fun parseOfficialCarbs(body: String): Pair<Double, Double?>? {
    val flat = body.replace(Regex("\\s+"), " ")
    val carb = CARB_TEXT.find(flat) ?: return null
    val grams = carb.groupValues[1].toDoubleOrNull() ?: return null
    if (grams < 0 || grams > 1000 || grams.isNaN()) return null
    val fiber = FIBER_TEXT.find(flat)?.groupValues?.get(1)?.toDoubleOrNull()
    return grams to fiber
}

fun pageMatchesName(body: String, url: String, name: String): Boolean {
    val hay = (url + " " + titleOf(body)).lowercase(Locale.US)
    val size = sizeWord(name)
    if (size != null && size !in hay) return false
    val tokens = nameTokens(name)
    if (tokens.isEmpty()) return false
    return tokens.all { it in hay }
}

fun officialCandidateUrls(chain: String, name: String): List<String> {
    if (chain != "mcdonalds") return emptyList()
    val size = sizeWord(name)
    val core = stripSizeWords(name)
    val slug = slugify(core)
    val base = "https://www.mcdonalds.com/us/en-us/product/"
    val urls = mutableListOf<String>()
    if ("caramel" in slug && "frappe" in slug && size != null) urls += base + "frappe-caramel-$size.html"
    if ("mocha" in slug && "frappe" in slug && size != null) urls += base + "frappe-mocha-$size.html"
    if ("vanilla" in slug && "cone" in slug) urls += base + "vanilla-cone.html"
    if (size != null && slug.isNotBlank()) urls += base + "$slug-$size.html"
    if (slug.isNotBlank()) urls += base + "$slug.html"
    return urls.distinct().filter { officialUrlAllowed(it) }
}

private val CARB_TEXT = Regex("""(\d+(?:\.\d+)?)\s*grams?\s+Total\s+Carbs""", RegexOption.IGNORE_CASE)
private val FIBER_TEXT = Regex("""Dietary Fiber:\s*(\d+(?:\.\d+)?)\s*g""", RegexOption.IGNORE_CASE)
private val SIZE_WORD = Regex("""\b(small|medium|large)\b""", RegexOption.IGNORE_CASE)
private val STOP = setOf("with", "and", "the", "shot", "add", "extra", "light")

private fun titleOf(body: String): String {
    val html = Regex("(?is)<title>(.*?)</title>").find(body)?.groupValues?.get(1)
    if (!html.isNullOrBlank()) return html
    return Regex("(?m)^Title:\\s*(.+)$").find(body)?.groupValues?.get(1).orEmpty()
}

private fun sizeWord(name: String): String? =
    SIZE_WORD.find(name)?.groupValues?.get(1)?.lowercase(Locale.US)

private fun stripSizeWords(name: String): String =
    SIZE_WORD.replace(name, " ").replace(Regex("\\s+"), " ").trim()

private fun nameTokens(name: String): List<String> =
    slugify(stripSizeWords(name)).split('-').filter { it.length >= 4 && it !in STOP }

internal fun slugify(name: String): String {
    val plain = name.lowercase(Locale.US)
        .replace('é', 'e')
        .replace('è', 'e')
        .replace('’', '\'')
        .replace(Regex("""[^a-z0-9]+"""), "-")
        .trim('-')
    return plain
}

private fun roleGuess(name: String): String {
    val text = name.lowercase(Locale.US)
    val side = listOf("cone", "mcflurry", "sundae", "pie", "cookie")
    if (side.any { it in text }) return "side"
    val drink = listOf("frappe", "frappé", "shake", "coke", "coffee", "latte", "tea", "sprite", "drink")
    if (drink.any { it in text }) return "drink"
    return ""
}

private fun cacheKey(chain: String, name: String) = chain + "\n" + name.trim().lowercase(Locale.US)
