package io.insulinriver.cairn.test.glasses

import io.insulinriver.cairn.test.net.GetResult
import io.insulinriver.cairn.test.net.NightscoutTransport
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Compiles on its own. Calls the glasses types when they exist and otherwise
 * returns an empty stand-in so the assertions fail.
 */
internal object GlassesHarness {
    fun card(
        entries: String?,
        device: String?,
        treatments: String?,
        nowMillis: Long,
        unitIsMgdl: Boolean,
        rangeLow: Double,
        rangeHigh: Double,
        tieDyeEnabled: Boolean = true,
    ): CardView {
        val cls = find("io.insulinriver.cairn.test.glasses.GlassesState") ?: return CardView.missing()
        val method = cls.methods.firstOrNull { it.name == "card" && it.parameterCount == 8 } ?: return CardView.missing()
        val result = method.invoke(null, entries, device, treatments, nowMillis, unitIsMgdl, rangeLow, rangeHigh, tieDyeEnabled)
        return CardView(
            spoken = str(result, "getSpoken"),
            glucoseLine = str(result, "getGlucoseLine"),
            iobLine = str(result, "getIobLine"),
            color = enumName(result, "getColorToken"),
            iobColor = enumName(result, "getIobColorToken"),
            graphNull = call(result, "getGraph") == null,
        )
    }

    fun graph(times: LongArray, mgdl: DoubleArray, pins: IntArray, nowMillis: Long, mmol: Boolean): GraphView? {
        val cls = find("io.insulinriver.cairn.test.glasses.GlassesGraph") ?: return GraphView.missing()
        val method = cls.methods.firstOrNull { it.name == "model" && it.parameterCount == 5 } ?: return GraphView.missing()
        val result = method.invoke(null, times, mgdl, pins, nowMillis, mmol) ?: return null
        val points = (call(result, "getPoints") as List<*>).map { item ->
            GraphPoint(call(item, "getAt") as Long, call(item, "getY") as Double, call(item, "getPin") as Int)
        }
        val segs = (call(result, "getSegments") as List<*>).map { item ->
            call(item, "getFrom") as Int to call(item, "getTo") as Int
        }
        return GraphView(
            yMin = call(result, "getYMin") as Double,
            yMax = call(result, "getYMax") as Double,
            xStart = call(result, "getXStart") as Long,
            xEnd = call(result, "getXEnd") as Long,
            points = points,
            segments = segs,
        )
    }

    fun pull(transport: NightscoutTransport, origin: String, token: String, nowMillis: Long): PullView {
        val cls = find("io.insulinriver.cairn.test.glasses.GlassesRead") ?: return PullView.missing()
        val method = cls.methods.firstOrNull { it.name == "pull" && it.parameterCount == 4 } ?: return PullView.missing()
        val result = method.invoke(null, transport, origin, token, nowMillis)
        @Suppress("UNCHECKED_CAST")
        val urls = call(result, "getUrls") as List<String>
        return PullView(
            entries = call(result, "getEntries") as String?,
            device = call(result, "getDevice") as String?,
            treatments = call(result, "getTreatments") as String?,
            urls = urls,
        )
    }

    fun play(transport: NightscoutTransport, ports: RecordingPorts): Boolean {
        val portsCls = find("io.insulinriver.cairn.test.glasses.SessionPorts") ?: return false
        val sessionCls = find("io.insulinriver.cairn.test.glasses.GlassesSession") ?: return false
        val proxy = Proxy.newProxyInstance(portsCls.classLoader, arrayOf(portsCls), ports)
        val ctor = sessionCls.getConstructor(NightscoutTransport::class.java, portsCls)
        val session = ctor.newInstance(transport, proxy)
        sessionCls.getMethod("onLaunch").invoke(session)
        return true
    }

    fun tieStops(): List<Pair<Int, Double>>? {
        val cfg = find("io.insulinriver.cairn.test.glasses.TieDyeConfig") ?: return null
        val raw = cfg.getField("TIEDYE_STOPS").get(null) as List<*>
        return raw.map { item -> (call(item, "getRgb") as Int) to (call(item, "getAtPercent") as Double) }
    }

    fun tieAngle(): Double? = find("io.insulinriver.cairn.test.glasses.TieDyeConfig")?.getField("TIEDYE_ANGLE_DEG")?.getDouble(null)

    fun tieEnabled(): Boolean? = find("io.insulinriver.cairn.test.glasses.TieDyeConfig")?.getField("TIEDYE_ENABLED")?.getBoolean(null)

    fun tieBand(): IntArray? {
        val cfg = find("io.insulinriver.cairn.test.glasses.TieDyeConfig") ?: return null
        return intArrayOf(
            cfg.getField("TIEDYE_MIN_MGDL").getInt(null),
            cfg.getField("TIEDYE_MAX_MGDL").getInt(null),
        )
    }

    fun tieMmolBand(): DoubleArray? {
        val cfg = find("io.insulinriver.cairn.test.glasses.TieDyeConfig") ?: return null
        return doubleArrayOf(
            cfg.getField("TIEDYE_MIN_MMOL").getDouble(null),
            cfg.getField("TIEDYE_MAX_MMOL").getDouble(null),
        )
    }

    fun tieTrends(): Set<String>? {
        val cfg = find("io.insulinriver.cairn.test.glasses.TieDyeConfig") ?: return null
        val raw = cfg.getField("TIEDYE_TRENDS").get(null) as Set<*>
        return raw.map { it.toString().substringAfterLast('.') }.toSet()
    }

    fun colorAt(t: Double): Int? {
        val cls = find("io.insulinriver.cairn.test.glasses.TieDye") ?: return null
        val method = cls.methods.firstOrNull { it.name == "colorAt" && it.parameterCount == 1 } ?: return null
        return method.invoke(null, t) as Int
    }

    fun png(text: String): ByteArray? {
        val cls = find("io.insulinriver.cairn.test.glasses.TieDye") ?: return null
        val method = cls.methods.firstOrNull { it.name == "png" && it.parameterCount == 1 } ?: return null
        return method.invoke(null, text) as ByteArray
    }

    private fun find(name: String): Class<*>? = try {
        Class.forName(name)
    } catch (_: ClassNotFoundException) {
        null
    }

    private fun call(target: Any?, name: String): Any? {
        if (target == null) return null
        val method = target.javaClass.methods.first { it.name == name && it.parameterCount == 0 }
        return try {
            method.invoke(target)
        } catch (e: InvocationTargetException) {
            throw e.cause ?: e
        }
    }

    private fun str(target: Any?, name: String): String = call(target, name) as String

    private fun enumName(target: Any?, name: String): String {
        val value = call(target, name) ?: return ""
        val named = value.javaClass.methods.first { it.name == "name" && it.parameterCount == 0 }
        return named.invoke(value) as String
    }
}

internal data class CardView(
    val spoken: String,
    val glucoseLine: String,
    val iobLine: String,
    val color: String,
    val iobColor: String,
    val graphNull: Boolean,
) {
    companion object {
        fun missing() = CardView("", "", "", "ABSENT", "ABSENT", true)
    }
}

internal data class GraphPoint(val at: Long, val y: Double, val pin: Int)

internal data class GraphView(
    val yMin: Double,
    val yMax: Double,
    val xStart: Long,
    val xEnd: Long,
    val points: List<GraphPoint>,
    val segments: List<Pair<Int, Int>>,
) {
    companion object {
        fun missing() = GraphView(-1.0, -1.0, -1L, -1L, emptyList(), emptyList())
    }
}

internal data class PullView(
    val entries: String?,
    val device: String?,
    val treatments: String?,
    val urls: List<String>,
) {
    companion object {
        fun missing() = PullView(null, null, null, emptyList())
    }
}

internal class RecordingPorts : InvocationHandler {
    val spoken = ArrayList<String>()
    val cards = ArrayList<ByteArray>()
    var clears = 0
    var removes = 0
    var stops = 0
    var successes = 0
    var failures = 0
    val scheduled = ArrayList<Pair<Long, Runnable>>()
    var now: Long = 0L
    var origin: String = "https://example.invalid"
    var token: String = "example-0123456789abcdef"
    var unitIsMgdl: Boolean = true
    var rangeLow: Double = 70.0
    var rangeHigh: Double = 180.0
    var tieDyeEnabled: Boolean = true

    override fun invoke(proxy: Any, method: Method, args: Array<out Any>?): Any? {
        return when (method.name) {
            "equals" -> proxy === args?.get(0)
            "hashCode" -> System.identityHashCode(proxy)
            "toString" -> "ports"
            "nowMillis" -> now
            "speak" -> { spoken += args!![0] as String; null }
            "sendCard" -> { cards += args!![0] as ByteArray; null }
            "clear" -> { clears += 1; null }
            "removeDisplay" -> { removes += 1; null }
            "stopSession" -> { stops += 1; null }
            "sendSuccess" -> { successes += 1; null }
            "sendFailure" -> { failures += 1; null }
            "schedule" -> {
                scheduled += (args!![0] as Long) to (args[1] as Runnable)
                null
            }
            "origin" -> origin
            "token" -> token
            "unitIsMgdl" -> unitIsMgdl
            "rangeLow" -> rangeLow
            "rangeHigh" -> rangeHigh
            "tieDyeEnabled" -> tieDyeEnabled
            else -> if (method.returnType == java.lang.Boolean.TYPE) false
            else if (method.returnType == java.lang.Long.TYPE) 0L
            else if (method.returnType == java.lang.Double.TYPE) 0.0
            else null
        }
    }
}

internal class ScriptTransport : NightscoutTransport {
    val urls = ArrayList<String>()
    var entries: String = "[]"
    var device: String = "[]"
    var treatments: String = "[]"
    var fail: String? = null

    override fun get(url: String, token: String): GetResult {
        urls += url
        val key = when {
            url.contains("entries") -> "entries"
            url.contains("devicestatus") -> "device"
            url.contains("treatments") -> "treatments"
            else -> "other"
        }
        if (fail == key) return GetResult(500, "")
        val body = when (key) {
            "entries" -> entries
            "device" -> device
            "treatments" -> treatments
            else -> ""
        }
        return GetResult(200, body)
    }
}
