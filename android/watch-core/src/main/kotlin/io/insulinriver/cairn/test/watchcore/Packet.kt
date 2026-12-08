package io.insulinriver.cairn.test.watchcore

/**
 * Read-only packet the phone forwards to the watch. It carries glucose fields
 * only. It never carries a Nightscout token, a site URL, or a write.
 */
data class SgvSample(val dateMillis: Long, val mgdl: Double?, val word: String?)

data class WearPacket(
    val sentAtMillis: Long,
    val phoneConnected: Boolean,
    val warmup: Boolean,
    val readingDateMillis: Long?,
    val mgdl: Double?,
    val sensorWord: String?,
    val direction: String?,
    val sensorMin: Double?,
    val sensorMax: Double?,
    val sensorLowLimit: Double?,
    val samples: List<SgvSample>,
    val iob: Double?,
    val iobDateMillis: Long?,
) {
    fun contentKey(): String = encode().lineSequence().filterNot { it.startsWith("sentAt=") }.joinToString("\n")
}

fun reducePacket(previous: WearPacket?, incoming: WearPacket): WearPacket {
    if (!incoming.phoneConnected && incoming.readingDateMillis == null && previous?.readingDateMillis != null) {
        return previous.copy(phoneConnected = false, sentAtMillis = incoming.sentAtMillis, warmup = incoming.warmup)
    }
    return incoming
}

fun faceInputOf(packet: WearPacket?, nowMillis: Long, watchSeesPhone: Boolean): FaceInput {
    if (packet == null) {
        return FaceInput(hasReading = false, phoneConnected = watchSeesPhone, warmup = false, nowMillis = nowMillis)
    }
    val connected = packet.phoneConnected && watchSeesPhone
    val has = packet.readingDateMillis != null && (packet.mgdl != null || packet.sensorWord != null)
    return FaceInput(
        hasReading = has,
        phoneConnected = connected,
        warmup = packet.warmup && !has,
        nowMillis = nowMillis,
        dateMillis = packet.readingDateMillis,
        mgdl = packet.mgdl,
        sensorWord = packet.sensorWord,
        direction = packet.direction,
        sensorMin = packet.sensorMin,
        sensorMax = packet.sensorMax,
        sensorLowLimit = packet.sensorLowLimit,
        iob = packet.iob,
    )
}

fun WearPacket.encode(): String = buildString {
    appendLine("LB1")
    appendLine("sentAt=$sentAtMillis")
    appendLine("phone=${if (phoneConnected) 1 else 0}")
    appendLine("warmup=${if (warmup) 1 else 0}")
    appendLine("date=${readingDateMillis ?: ""}")
    appendLine("mgdl=${mgdl ?: ""}")
    appendLine("word=${sensorWord ?: ""}")
    appendLine("direction=${direction ?: ""}")
    appendLine("sensorMin=${sensorMin ?: ""}")
    appendLine("sensorMax=${sensorMax ?: ""}")
    appendLine("sensorLow=${sensorLowLimit ?: ""}")
    appendLine("iob=${iob ?: ""}")
    appendLine("iobDate=${iobDateMillis ?: ""}")
    for (sample in samples) {
        val value = sample.word ?: sample.mgdl?.toString() ?: ""
        appendLine("sample=${sample.dateMillis}:$value")
    }
}

fun decodePacket(text: String): WearPacket {
    var sentAt = 0L
    var phone = false
    var warmup = false
    var date: Long? = null
    var mgdl: Double? = null
    var word: String? = null
    var direction: String? = null
    var sensorMin: Double? = null
    var sensorMax: Double? = null
    var sensorLow: Double? = null
    var iob: Double? = null
    var iobDate: Long? = null
    val samples = ArrayList<SgvSample>()
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty() || line == "LB1") continue
        val key = line.substringBefore("=")
        val value = line.substringAfter("=", "")
        when (key) {
            "sentAt" -> sentAt = value.toLong()
            "phone" -> phone = value == "1"
            "warmup" -> warmup = value == "1"
            "date" -> date = value.toLongOrNull()
            "mgdl" -> mgdl = value.toDoubleOrNull()
            "word" -> word = value.ifEmpty { null }
            "direction" -> direction = value.ifEmpty { null }
            "sensorMin" -> sensorMin = value.toDoubleOrNull()
            "sensorMax" -> sensorMax = value.toDoubleOrNull()
            "sensorLow" -> sensorLow = value.toDoubleOrNull()
            "iob" -> iob = value.toDoubleOrNull()
            "iobDate" -> iobDate = value.toLongOrNull()
            "sample" -> {
                val stamp = value.substringBefore(":").toLong()
                val body = value.substringAfter(":")
                when (body) {
                    "LOW", "HIGH" -> samples += SgvSample(stamp, null, body)
                    "" -> Unit
                    else -> samples += SgvSample(stamp, body.toDouble(), null)
                }
            }
        }
    }
    return WearPacket(sentAt, phone, warmup, date, mgdl, word, direction, sensorMin, sensorMax, sensorLow, samples, iob, iobDate)
}

fun packetFromNightscout(
    entriesJson: String?,
    deviceJson: String?,
    phoneConnected: Boolean,
    sentAtMillis: Long,
    warmupHint: Boolean = false,
): WearPacket {
    val rows = entriesJson?.let { parseJson(it) as? Json.Arr }?.items.orEmpty()
    val parsed = rows.mapNotNull { item -> (item as? Json.Obj)?.let { readSgv(it) } }
        .sortedBy { it.dateMillis }
    val latest = parsed.lastOrNull()
    val warmup = warmupHint || (latest == null && rows.any { (it as? Json.Obj)?.str("sensorState") == "warmup" })
    val samples = parsed.mapNotNull { row ->
        val mg = row.mgdl ?: return@mapNotNull null
        SgvSample(row.dateMillis, mg, null)
    }
    val iob = readIob(deviceJson)
    return WearPacket(
        sentAtMillis = sentAtMillis,
        phoneConnected = phoneConnected,
        warmup = warmup && latest == null,
        readingDateMillis = latest?.dateMillis,
        mgdl = latest?.mgdl,
        sensorWord = latest?.word,
        direction = latest?.direction,
        sensorMin = latest?.sensorMin,
        sensorMax = latest?.sensorMax,
        sensorLowLimit = latest?.sensorLow,
        samples = samples,
        iob = iob?.first,
        iobDateMillis = iob?.second,
    )
}

private data class SgvRow(
    val dateMillis: Long,
    val mgdl: Double?,
    val word: String?,
    val direction: String?,
    val sensorMin: Double?,
    val sensorMax: Double?,
    val sensorLow: Double?,
)

private fun readSgv(obj: Json.Obj): SgvRow? {
    val type = obj.str("type")
    if (type != null && type != "sgv") return null
    val date = obj.num("date")?.toLong() ?: obj.str("dateString")?.let { parseIso(it) } ?: return null
    val word = when (val raw = obj.any("sgv")) {
        is Json.Str -> raw.value.takeIf { it == "LOW" || it == "HIGH" }
        else -> null
    }
    val mgdl = if (word == null) obj.num("sgv")?.takeIf { it > 0.0 && it <= 1500.0 } else null
    if (word == null && mgdl == null) return null
    return SgvRow(
        dateMillis = date,
        mgdl = mgdl,
        word = word,
        direction = obj.str("direction"),
        sensorMin = obj.num("sensorMin") ?: obj.num("sensor_min"),
        sensorMax = obj.num("sensorMax") ?: obj.num("sensor_max"),
        sensorLow = obj.num("sensorLowLimit") ?: obj.num("sensor_low_limit"),
    )
}

private fun readIob(deviceJson: String?): Pair<Double, Long?>? {
    val rows = deviceJson?.let { parseJson(it) as? Json.Arr }?.items.orEmpty()
    var best: Pair<Double, Long?>? = null
    var bestAt = Long.MIN_VALUE
    for (item in rows) {
        val obj = item as? Json.Obj ?: continue
        val openaps = obj.obj("openaps") ?: continue
        val iobNode = openaps.any("iob")
        val iobObj = when (iobNode) {
            is Json.Obj -> iobNode
            is Json.Arr -> iobNode.items.firstOrNull() as? Json.Obj
            else -> null
        } ?: continue
        val value = iobObj.num("iob") ?: continue
        val at = iobObj.str("time")?.let { parseIso(it) }
            ?: iobObj.str("timestamp")?.let { parseIso(it) }
            ?: obj.str("created_at")?.let { parseIso(it) }
        val rank = at ?: Long.MIN_VALUE
        if (best == null || rank >= bestAt) {
            best = value to at
            bestAt = rank
        }
    }
    return best
}

private fun parseIso(text: String): Long? = try {
    java.time.Instant.parse(text).toEpochMilli()
} catch (_: Exception) {
    null
}

sealed class Json {
    data class Obj(val map: Map<String, Json>) : Json()
    data class Arr(val items: List<Json>) : Json()
    data class Str(val value: String) : Json()
    data class Num(val value: Double) : Json()
    data class Bool(val value: Boolean) : Json()
    data object Null : Json()
}

private fun Json.Obj.str(key: String): String? = (map[key] as? Json.Str)?.value
private fun Json.Obj.num(key: String): Double? = when (val v = map[key]) {
    is Json.Num -> v.value
    is Json.Str -> v.value.toDoubleOrNull()
    else -> null
}
private fun Json.Obj.obj(key: String): Json.Obj? = map[key] as? Json.Obj
private fun Json.Obj.any(key: String): Json? = map[key]

fun parseJson(text: String): Json {
    val parser = JsonParser(text)
    return parser.parseValue()
}

private class JsonParser(private val text: String) {
    private var i = 0

    fun parseValue(): Json {
        skip()
        if (i >= text.length) return Json.Null
        return when (text[i]) {
            '{' -> parseObj()
            '[' -> parseArr()
            '"' -> Json.Str(parseString())
            't' -> { i += 4; Json.Bool(true) }
            'f' -> { i += 5; Json.Bool(false) }
            'n' -> { i += 4; Json.Null }
            else -> parseNum()
        }
    }

    private fun parseObj(): Json.Obj {
        expect('{')
        val map = LinkedHashMap<String, Json>()
        skip()
        if (peek('}')) return Json.Obj(map)
        while (true) {
            skip()
            val key = parseString()
            skip()
            expect(':')
            map[key] = parseValue()
            skip()
            if (peek('}')) break
            expect(',')
        }
        return Json.Obj(map)
    }

    private fun parseArr(): Json.Arr {
        expect('[')
        val items = ArrayList<Json>()
        skip()
        if (peek(']')) return Json.Arr(items)
        while (true) {
            items += parseValue()
            skip()
            if (peek(']')) break
            expect(',')
        }
        return Json.Arr(items)
    }

    private fun parseString(): String {
        expect('"')
        val out = StringBuilder()
        while (i < text.length) {
            val c = text[i++]
            when (c) {
                '"' -> return out.toString()
                '\\' -> {
                    val e = text[i++]
                    out.append(when (e) {
                        '"' -> '"'
                        '\\' -> '\\'
                        '/' -> '/'
                        'n' -> '\n'
                        't' -> '\t'
                        'u' -> {
                            val hex = text.substring(i, i + 4)
                            i += 4
                            hex.toInt(16).toChar()
                        }
                        else -> e
                    })
                }
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    private fun parseNum(): Json.Num {
        val start = i
        if (text[i] == '-') i++
        while (i < text.length && (text[i].isDigit() || text[i] == '.' || text[i] == 'e' || text[i] == 'E' || text[i] == '+')) i++
        return Json.Num(text.substring(start, i).toDouble())
    }

    private fun skip() {
        while (i < text.length && text[i].isWhitespace()) i++
    }

    private fun expect(c: Char) {
        skip()
        if (i >= text.length || text[i] != c) error("expected $c at $i")
        i++
    }

    private fun peek(c: Char): Boolean {
        skip()
        if (i < text.length && text[i] == c) {
            i++
            return true
        }
        return false
    }
}

/** Capability the watch advertises. The phone finds the watch by this, never by package name. */
const val GLUCOSE_CAPABILITY = "longboard_glucose"

/** Data path derived from the install package so a Play applicationId override stays in sync. */
fun glucoseDataPath(packageName: String): String {
    val name = packageName.trim()
    require(name.isNotEmpty() && '/' !in name && ' ' !in name) { "package name" }
    return "/$name/glucose"
}
