package io.insulinriver.cairn.test.accept13

import android.app.Notification
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import org.json.JSONObject
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private val cairnWord = Regex("\\bCairn\\b", RegexOption.IGNORE_CASE)
private val riverWord = Regex("\\bRiver\\b")
private val forbiddenControl = Regex("confirm|copy \\d+ ?g|send|bolus|tap to confirm", RegexOption.IGNORE_CASE)
private val colorLiteral = Regex("""Color\(\s*0x([0-9A-Fa-f]{8})\s*\)""")
private val hexLiteral = Regex("""#([0-9A-Fa-f]{6})\b""")
private val alphaCopy = Regex("""\.\s*copy\(\s*alpha\s*=\s*([0-9]*\.?[0-9]+)f?\s*\)""")
private val allowedAlpha = setOf(0.84, 0.15, 0.74, 0.78)

fun paletteRgbs(paletteFile: File): Set<String> {
    val json = JSONObject(paletteFile.readText())
    val out = HashSet<String>()
    fun take(arrayName: String) {
        val array = json.optJSONArray(arrayName) ?: return
        for (i in 0 until array.length()) {
            val hex = array.getJSONObject(i).getString("hex").removePrefix("#").uppercase()
            out += hex
        }
    }
    take("core")
    take("supporting")
    val paper = json.getJSONObject("derived_tints").keys().asSequence()
        .map { json.getJSONObject("derived_tints").getString(it) }
        .first()
    out += paper.uppercase()
    return out
}

fun nameFailures(texts: List<String>): List<String> {
    val out = ArrayList<String>()
    for (text in texts) {
        if (cairnWord.containsMatchIn(text)) {
            out += "D1 \"$text\": Cairn vs Longboard"
        }
        val stripped = text.replace("Insulin River", "")
        if (riverWord.containsMatchIn(stripped)) {
            out += "D1 \"$text\": River vs Insulin River only"
        }
    }
    return out
}

fun appBarFailures(texts: List<String>): List<String> =
    if (texts.any { it == "Longboard" }) emptyList()
    else listOf("D1 app bar: ${texts.firstOrNull { it.isNotBlank() } ?: "missing"} vs Longboard")

fun lockupFailures(texts: List<String>, where: String): List<String> =
    if (texts.any { it.contains("Longboard by Insulin River") }) emptyList()
    else listOf("D1 $where: missing vs Longboard by Insulin River")

fun taglineFailures(texts: List<String>): List<String> =
    texts.filter { it.contains("Longboard rides the wave", ignoreCase = true) }
        .map { "D2 \"$it\": tagline vs absent" }

fun taglineSourceFailures(javaRoot: File): List<String> {
    val hits = ArrayList<String>()
    javaRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
        file.readLines().forEachIndexed { index, line ->
            if (line.contains("R.string.tagline")) hits += "${file.name}:${index + 1}"
        }
    }
    return if (hits.isEmpty()) emptyList() else listOf("D2 R.string.tagline: ${hits.joinToString()} vs no reference")
}

fun notificationFailures(notice: Notification, kind: String): List<String> {
    val out = ArrayList<String>()
    val actions = notice.actions?.size ?: 0
    if (actions != 0) out += "D3 $kind: $actions actions vs none"
    val title = notice.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    if (cairnWord.containsMatchIn(title)) out += "D3 $kind title: $title vs no Cairn"
    if (notice.smallIcon?.resId == android.R.drawable.ic_dialog_info) {
        out += "D3 $kind icon: android.R.drawable.ic_dialog_info vs monochrome mark"
    }
    val color = notice.color
    if (color != 0xFF1C1951.toInt()) out += "D3 $kind color: ${color.toUInt().toString(16)} vs ff1c1951"
    return out
}

fun contentIntentFailures(className: String?, openExtra: String?, componentPackage: String?, expectedPackage: String): List<String> {
    val out = ArrayList<String>()
    if (openExtra != "entry") out += "D3 contentIntent: EXTRA_OPEN ${openExtra ?: "missing"} vs entry"
    if (componentPackage != expectedPackage) out += "D3 contentIntent package: ${componentPackage ?: "missing"} vs $expectedPackage"
    if (className == null || !className.endsWith("MainActivity")) {
        out += "D3 contentIntent: ${className ?: "missing"} vs MainActivity"
    }
    return out
}

fun questionButtonReport(count: Int): String = "NOTE D3 question buttons: $count"

fun carbSheetFailures(present: Boolean, clickableLabels: List<String>, texts: List<String>, help: String?): List<String> {
    val out = ArrayList<String>()
    if (!present) out += "D4 carb-sheet: missing vs testTag carb-sheet"
    if (present && clickableLabels.sorted() != listOf("Close", "Open AAPS")) {
        out += "D4 clickables: ${clickableLabels.joinToString()} vs Open AAPS, Close"
    }
    if (present && texts.none { it == "Carbs from your receipt" }) {
        out += "D4 title: missing vs Carbs from your receipt"
    }
    if (present && help != "Opens AAPS. The carbs field is empty.") {
        out += "D4 help: ${help ?: "missing"} vs Opens AAPS. The carbs field is empty."
    }
    val banned = texts.filter { forbiddenControl.containsMatchIn(it) }
    if (banned.isNotEmpty()) out += "D4 banned: ${banned.joinToString(" | ")} vs none"
    return out
}

fun openAapsNeutralFailures(fillDeltaE: Double, borderInked: Boolean): List<String> {
    val out = ArrayList<String>()
    if (fillDeltaE >= 5.0) out += "D4 Open AAPS fill: deltaE ${"%.1f".format(fillDeltaE)} vs <5"
    if (!borderInked) out += "D4 Open AAPS border: no ink vs inked border"
    return out
}

data class IntentShape(
    val action: String?,
    val categories: Set<String>,
    val extraCount: Int,
    val data: String?,
    val componentPackage: String?,
    val expectedPackage: String = "info.nightscout.androidaps",
)

fun intentShapeFailures(shape: IntentShape): List<String> {
    val out = ArrayList<String>()
    if (shape.action != Intent.ACTION_MAIN) out += "D5 action: ${shape.action ?: "missing"} vs MAIN"
    if (shape.categories != setOf(Intent.CATEGORY_LAUNCHER)) {
        out += "D5 categories: ${shape.categories} vs LAUNCHER"
    }
    if (shape.extraCount != 0) out += "D5 extras: ${shape.extraCount} vs none"
    if (shape.data != null) out += "D5 data: ${shape.data} vs none"
    if (shape.componentPackage != shape.expectedPackage) {
        out += "D5 component: ${shape.componentPackage ?: "missing"} vs ${shape.expectedPackage}"
    }
    return out
}

private val ownPackage = "io.insulinriver.cairn.test"
private val explicitOwnIntent = Regex("""Intent\s*\(\s*[^,()\n]+,\s*([A-Za-z0-9_.]+)::class\.java\s*\)(?!\s*\.)""")

/**
 * Deny by default. The only Intent a UI file may build is Intent(ctx, OwnClass::class.java)
 * with no further call on that value. aapsLaunchIntent is the helper and is not an Intent
 * constructor. Everything else is rejected.
 */
fun intentSnippetFailures(source: String): List<String> {
    val out = ArrayList<String>()
    val imports = source.lineSequence().filter { it.trim().startsWith("import ") }.map { it.trim().removePrefix("import ").removeSuffix(";") }.toList()
    fun ownClass(name: String): Boolean {
        if (name.startsWith("$ownPackage.")) return true
        if ('.' in name) return false
        val imported = imports.find { it.endsWith(".$name") }
        if (imported != null) return imported.startsWith("$ownPackage.")
        return true
    }
    val banned = listOf(
        Regex("""(?<![A-Za-z0-9_])(?!get)[A-Za-z0-9]*Extras\s*\(""") to "Extras",
        Regex("""(?<![A-Za-z0-9_])(?!get)[A-Za-z0-9]*Extra\s*\(""") to "Extra",
        Regex("""(?<![A-Za-z0-9_])setDataAndType\s*\(""") to "setDataAndType",
        Regex("""(?<![A-Za-z0-9_])setData\s*\(""") to "setData",
        Regex("""(?<![A-Za-z0-9_])setType\s*\(""") to "setType",
        Regex("""(?<![A-Za-z0-9_])setAction\s*\(""") to "setAction",
        Regex("""\.action\s*=""") to "action assignment",
        Regex("""\.component\s*=""") to "component assignment",
        Regex("""\.data\s*=""") to "data assignment",
        Regex("""\.type\s*=""") to "type assignment",
        Regex("""\.`package`\s*=""") to "package assignment",
        Regex("""(?<![A-Za-z0-9_])setPackage\s*\(""") to "setPackage",
        Regex("""(?<![A-Za-z0-9_])setClassName\s*\(""") to "setClassName",
        Regex("""(?<![A-Za-z0-9_])setComponent\s*\(""") to "setComponent",
        Regex("""(?<![A-Za-z0-9_])ComponentName\s*\(""") to "ComponentName",
        Regex("""import\s+[A-Za-z0-9_.]*\b(Intent|ComponentName|PendingIntent|Uri)\s+as\s+[A-Za-z0-9_]+\b""") to "import alias",
        Regex("""(?<![A-Za-z0-9_])startActivityForResult\b""") to "startActivityForResult",
        Regex("""(?<![A-Za-z0-9_])PendingIntent\s*\.""") to "PendingIntent",
        Regex("""(?<![A-Za-z0-9_])openUri\b""") to "openUri",
        Regex("""(?<![A-Za-z0-9_])LocalUriHandler\b""") to "LocalUriHandler",
        Regex("""(?<![A-Za-z0-9_])ACTION_VIEW\b""") to "ACTION_VIEW",
        Regex("""import\s+info\.nightscout\.androidaps\b""") to "AAPS import",
        Regex("""\w*Broadcast\w*""") to "Broadcast",
        Regex("""(?<![A-Za-z0-9_])parseUri\s*\(""") to "parseUri",
        Regex("""(?<![A-Za-z0-9_])getLaunchIntentForPackage\s*\(""") to "getLaunchIntentForPackage",
    )
    for ((pattern, name) in banned) {
        val hit = pattern.find(source) ?: continue
        out += "D5 $name: ${hit.value} vs absent"
    }
    val constructors = Regex("""Intent\s*\(""").findAll(source).count()
    val allowed = explicitOwnIntent.findAll(source).count { ownClass(it.groupValues[1]) }
    if (constructors != allowed) {
        out += "D5 Intent: $constructors constructors, $allowed own explicit with no further call vs only Intent(ctx, OwnClass::class.java)"
    }
    val start = Regex("""startActivity\s*\(\s*""")
    for (call in start.findAll(source)) {
        val rest = source.substring(call.range.last + 1)
        val wrapped = Regex("""^Intent\s*\(\s*[^,()\n]+,\s*([A-Za-z0-9_.]+)::class\.java\s*\)\s*\)""").find(rest)
        if (wrapped == null || !ownClass(wrapped.groupValues[1])) {
            out += "D5 startActivity: ${rest.take(60).trim()} vs Intent(ctx, OwnClass::class.java)"
        }
    }
    return out
}

fun networkSnippetFailures(source: String): List<String> {
    val out = ArrayList<String>()
    val banned = listOf(
        Regex("""java\.net\.""") to "java.net",
        Regex("""(?<![A-Za-z0-9_])URL\s*\(""") to "URL",
        Regex("""(?<![A-Za-z0-9_])openStream\s*\(""") to "openStream",
        Regex("""(?<![A-Za-z0-9_])openConnection\s*\(""") to "openConnection",
        Regex("""URL\s*\([^)\n]*\)\s*\.readText\s*\(""") to "URL.readText",
        Regex("""(?<![A-Za-z0-9_])HttpURLConnection\b""") to "HttpURLConnection",
        Regex("""(?<![A-Za-z0-9_])Socket\s*\(""") to "Socket",
        Regex("""import\s+(?:okhttp3|io\.ktor|retrofit2)\b""") to "http client import",
        Regex("""Uri\.parse\(\s*"http""") to "Uri.parse http",
    )
    for ((pattern, name) in banned) {
        val hit = pattern.find(source) ?: continue
        out += "D5 network $name: ${hit.value} vs absent"
    }
    return out
}

fun uiNetworkFailures(uiRoot: File): List<String> {
    if (!uiRoot.isDirectory) return listOf("D5 network ui source: missing vs scanned")
    val out = ArrayList<String>()
    uiRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
        networkSnippetFailures(file.readText()).forEach { hit ->
            out += "D5 ${file.relativeTo(uiRoot).path}: ${hit.removePrefix("D5 ")}"
        }
    }
    return out
}

fun uiIntentSourceFailures(uiRoot: File): List<String> {
    if (!uiRoot.isDirectory) return listOf("D5 ui source: missing vs scanned")
    val out = ArrayList<String>()
    uiRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
        val hits = intentSnippetFailures(file.readText())
        hits.forEach { hit ->
            out += "D5 ${file.relativeTo(uiRoot).path}: ${hit.removePrefix("D5 ")}"
        }
    }
    return out
}

/** F7. "Cairn" inside a string literal. Identifiers, imports, and Theme.Cairn are not literals. */
fun cairnLiteralFailures(files: List<File>): List<String> {
    val word = Regex("""\bCairn\b""")
    val out = ArrayList<String>()
    for (file in files) {
        if (!file.isFile) continue
        file.readLines().forEachIndexed { index, line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("import ") || trimmed.startsWith("package ")) return@forEachIndexed
            for (literal in stringLiterals(line)) {
                if (word.containsMatchIn(literal) && !literal.contains("Theme.Cairn")) {
                    out += "D1 ${file.name}:${index + 1}: \"$literal\" vs no Cairn literal"
                }
            }
        }
    }
    return out
}

private fun stringLiterals(line: String): List<String> {
    val out = ArrayList<String>()
    var i = 0
    while (i < line.length) {
        if (line[i] != '"') {
            i += 1
            continue
        }
        val start = i + 1
        i += 1
        val body = StringBuilder()
        while (i < line.length) {
            if (line[i] == '\\' && i + 1 < line.length) {
                body.append(line[i + 1])
                i += 2
                continue
            }
            if (line[i] == '"') break
            body.append(line[i])
            i += 1
        }
        if (i < line.length && line[i] == '"') out += body.toString()
        i += 1
        if (start > line.length) break
    }
    return out
}

fun paletteSourceFailures(roots: List<File>, allowed: Set<String>): List<String> {
    val out = ArrayList<String>()
    for (root in roots) {
        if (!root.exists()) continue
        val files = if (root.isFile) listOf(root) else root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.toList()
        for (file in files) {
            val text = file.readText()
            for (match in colorLiteral.findAll(text)) {
                val argb = match.groupValues[1].uppercase()
                val rgb = argb.substring(2)
                val alpha = argb.substring(0, 2)
                if (rgb !in allowed) out += "D6 ${file.name}: #$rgb vs palette"
                if (alpha != "FF") out += "D6 ${file.name}: alpha $alpha vs opaque or scrim"
            }
            for (match in hexLiteral.findAll(text)) {
                val rgb = match.groupValues[1].uppercase()
                if (rgb !in allowed && rgb.length == 6) out += "D6 ${file.name}: #$rgb vs palette"
            }
            for (match in alphaCopy.findAll(text)) {
                val alpha = match.groupValues[1].toDoubleOrNull() ?: continue
                if (alpha < 0.999 && allowedAlpha.none { abs(it - alpha) < 0.001 }) {
                    out += "D6 ${file.name}: alpha $alpha vs 0.84, 0.15, 0.74 or 0.78"
                }
            }
        }
    }
    return out.distinct()
}

fun backgroundFailures(bitmap: Bitmap, dark: Boolean): List<String> {
    val pixels = bitmap.asImageBitmap().toPixelMap()
    val samples = ArrayList<Int>()
    val stepX = (pixels.width / 16).coerceAtLeast(1)
    val stepY = (pixels.height / 24).coerceAtLeast(1)
    var y = stepY
    while (y < pixels.height) {
        var x = stepX
        while (x < pixels.width) {
            samples += packedRgb(pixels[x, y])
            x += stepX
        }
        y += stepY
    }
    if (samples.isEmpty()) return listOf("D6 background: empty vs ${if (dark) "Night Indigo" else "Paper"}")
    val median = medianPacked(samples)
    val target = if (dark) AndroidColor.parseColor("#1C1951") else AndroidColor.parseColor("#FCF6DE")
    val delta = deltaE2000(colorOf(median), colorOf(target))
    return if (delta < 2.0) emptyList()
    else listOf("D6 background: #${hex(median)} deltaE ${"%.2f".format(delta)} vs ${if (dark) "#1C1951" else "#FCF6DE"}")
}

/**
 * The 60–190 axis makes the 70–180 band most of the chart, so a median pixel is the band.
 * The plot background and the band both have to be present.
 */
fun chartSurfaceFailures(bitmap: Bitmap, dark: Boolean): List<String> {
    val pixels = bitmap.asImageBitmap().toPixelMap()
    val paper = if (dark) AndroidColor.parseColor("#1C1951") else AndroidColor.parseColor("#FCF6DE")
    val band = if (dark) AndroidColor.parseColor("#0E3C61") else AndroidColor.parseColor("#C0E0CB")
    var paperCount = 0
    var bandCount = 0
    val stepX = (pixels.width / 16).coerceAtLeast(1)
    val stepY = (pixels.height / 24).coerceAtLeast(1)
    var y = stepY
    while (y < pixels.height) {
        var x = stepX
        while (x < pixels.width) {
            val sample = colorOf(packedRgb(pixels[x, y]))
            if (deltaE2000(sample, colorOf(paper)) < 8.0) paperCount += 1
            if (deltaE2000(sample, colorOf(band)) < 8.0) bandCount += 1
            x += stepX
        }
        y += stepY
    }
    val out = ArrayList<String>()
    if (paperCount == 0) out += "D6 chart background: missing vs ${if (dark) "#1C1951" else "#FCF6DE"}"
    if (bandCount == 0) out += "D6 chart band: missing vs 70–180"
    return out
}

fun glucoseInkFailures(median: Color?): List<String> {
    if (median == null) return listOf("D6 glucose ink: missing vs in-range teal")
    val target = Color(0xFF3EE8C8)
    val delta = deltaE2000(median, target)
    return if (delta < 5.0) emptyList() else listOf("D6 glucose ink: deltaE ${"%.1f".format(delta)} vs <5 of in-range teal")
}

data class LauncherMeasure(
    val iconAttr: String,
    val adaptive: Boolean,
    val hasForeground: Boolean,
    val hasMonochrome: Boolean,
    val backgroundHex: String,
    val centerOffsetX: Int,
    val centerOffsetY: Int,
    val diameterPx: Int,
    val meanError: Double,
    val sourceSha: String,
    val designPackSha: String,
)

fun launcherMeasure(resRoot: File, circleSource: File, foregroundOverride: Bitmap? = null): LauncherMeasure {
    val manifest = File(resRoot.parentFile, "AndroidManifest.xml")
    val iconAttr = manifest.takeIf { it.isFile }?.readText()?.lineSequence()?.firstOrNull { "android:icon=" in it }?.trim().orEmpty()
    val adaptiveFile = File(resRoot, "mipmap-anydpi-v26/ic_launcher.xml")
    val adaptiveText = if (adaptiveFile.isFile) adaptiveFile.readText() else ""
    val adaptive = adaptiveText.contains("<adaptive-icon")
    val foregroundRef = xmlDrawable(adaptiveText, "foreground")
    val monochromeRef = xmlDrawable(adaptiveText, "monochrome")
    val backgroundRef = xmlDrawable(adaptiveText, "background")
    val backgroundHex = colorHex(resRoot, backgroundRef)
    val foreground = foregroundOverride ?: bitmapFor(resRoot, foregroundRef, "mipmap-xxxhdpi")
    val box = foreground?.let { alphaBBox(it) }
    val diameter = if (box == null) 0 else maxOf((box.right - box.left).toInt(), (box.bottom - box.top).toInt())
    val centerX = if (box == null || foreground == null) Int.MAX_VALUE else ((box.left + box.right) / 2f - foreground.width / 2f).toInt()
    val centerY = if (box == null || foreground == null) Int.MAX_VALUE else ((box.top + box.bottom) / 2f - foreground.height / 2f).toInt()
    val error = try {
        if (foreground == null || !circleSource.isFile || diameter <= 0) {
            255.0
        } else {
            val source = decodeDesignPng(circleSource)
            val sourceBox = alphaBBox(source)
            if (sourceBox == null) {
                255.0
            } else {
                val cropped = cropToInk(foreground, box!!)
                val scaled = scaleTo(cropToInk(source, sourceBox), cropped.width, cropped.height)
                meanChannelError(cropped, scaled)
            }
        }
    } catch (_: Exception) {
        255.0
    }
    val sums = File(circleSource.parentFile?.parentFile, "SHA256SUMS")
    val listed = sums.takeIf { it.isFile }?.readLines()?.firstOrNull { line ->
        line.trim().endsWith("assets/${circleSource.name}")
    }?.substringBefore(" ")?.trim().orEmpty()
    return LauncherMeasure(
        iconAttr.ifEmpty { "missing" },
        adaptive,
        foregroundRef.isNotEmpty(),
        monochromeRef.isNotEmpty(),
        backgroundHex.ifEmpty { "missing" },
        centerX,
        centerY,
        diameter,
        error,
        sha256File(circleSource),
        listed,
    )
}

fun launcherFailures(measure: LauncherMeasure): List<String> {
    val out = ArrayList<String>()
    if (!measure.adaptive || !measure.hasForeground || !measure.hasMonochrome) {
        out += "D7 launcher: ${measure.iconAttr} foreground=${measure.hasForeground} monochrome=${measure.hasMonochrome} vs adaptive icon"
    }
    if (!measure.backgroundHex.equals("1C1951", ignoreCase = true)) {
        out += "D7 background: ${measure.backgroundHex} vs #1C1951"
    }
    if (kotlin.math.abs(measure.centerOffsetX) > 2 || kotlin.math.abs(measure.centerOffsetY) > 2) {
        out += "D7 centre: ${measure.centerOffsetX},${measure.centerOffsetY}px vs within 2px"
    }
    if (measure.diameterPx !in 237..243) out += "D7 diameter: ${measure.diameterPx}px vs 240±3"
    if (measure.meanError >= 20.0) {
        out += "D7 foreground: mean error ${"%.2f".format(measure.meanError)} vs <20 of longboard-board-v2-1024.png"
    }
    if (measure.sourceSha.isEmpty() || measure.sourceSha != measure.designPackSha) {
        out += "D7 source sha: ${measure.sourceSha.ifEmpty { "missing" }} vs ${measure.designPackSha.ifEmpty { "missing" }}"
    }
    return out
}

fun boardLogoFailures(descriptions: List<String>, resourcePresent: Boolean, resourceSha: String, markSha: String, fullSha: String): List<String> {
    val out = ArrayList<String>()
    if (descriptions.none { it == "Longboard board logo" }) {
        out += "D7 board logo: ${descriptions.firstOrNull { it.contains("logo", ignoreCase = true) } ?: "absent"} vs contentDescription Longboard board logo"
    }
    if (!resourcePresent) {
        out += "D7 board resource: absent vs longboard-board-v2-mark.png"
    } else if (resourceSha != markSha && resourceSha != fullSha) {
        out += "D7 board sha: $resourceSha vs mark or full board"
    }
    return out
}

fun tileUnitFailures(iobText: String, cobText: String, profileText: String, profileName: String): List<String> {
    val out = ArrayList<String>()
    fun unitOk(text: String, suffix: String) = text.endsWith(suffix) || text == "—" || text == "–"
    val iobOk = unitOk(iobText, " U") || iobText.contains(" U · ") ||
        iobText == "Can't confirm IOB. Check AAPS." || iobText == "IOB updating. Check AAPS."
    if (!iobOk) out += "D8 IOB tile: ${iobText.ifEmpty { "missing" }} vs a unit, an aged unit, or the fail-closed line"
    if (!unitOk(cobText, " g")) out += "D8 COB tile: ${cobText.ifEmpty { "missing" }} vs ends with \" g\" or em dash"
    if (profileText.isEmpty() || !profileText.contains(profileName)) {
        out += "D8 PROFILE tile: ${profileText.ifEmpty { "missing" }} vs $profileName"
    }
    return out
}

fun bareNumberFailures(text: String): List<String> =
    if (text.endsWith(" U") || text.endsWith(" g") || text == "—" || text == "–") emptyList()
    else listOf("D8 \"$text\": no unit vs ends with U or g")

fun exampleBadgeFailures(texts: List<String>, exampleMode: Boolean, where: String): List<String> {
    val has = texts.any { it.contains("EXAMPLE DATA") }
    return if (exampleMode && !has) listOf("D9 $where: missing vs EXAMPLE DATA")
    else if (!exampleMode && has) listOf("D9 $where: EXAMPLE DATA vs absent on live data")
    else emptyList()
}

fun exampleGramFailures(itemTexts: List<String>, exampleMode: Boolean): List<String> {
    if (!exampleMode) return emptyList()
    val grams = itemTexts.filter { Regex("""\d+(\.\d+)?\s*g\b""").containsMatchIn(it) }
    val bare = grams.filter { !it.contains("example", ignoreCase = true) }
    return if (bare.isEmpty()) emptyList() else listOf("D9 grams: ${bare.joinToString()} vs each gram labeled example")
}

fun versionFailures(code: Int, name: String): List<String> {
    val out = ArrayList<String>()
    if (code != 70) out += "D10 versionCode: $code vs 70"
    if (name != "0.7.0-shadow") out += "D10 versionName: $name vs 0.7.0-shadow"
    return out
}

fun dockFailures(labelsInOrder: List<String>, selectedFill: Color?, dark: Boolean): List<String> {
    val out = ArrayList<String>()
    val expected = listOf("Today", "AAPS", "Why", "Settings")
    if (labelsInOrder != expected) out += "D11 tabs: ${labelsInOrder.joinToString()} vs ${expected.joinToString()}"
    if (selectedFill == null) {
        out += "D11 pill: missing vs nav indicator"
    } else {
        val target = io.insulinriver.cairn.test.ui.theme.navIndicator(dark)
        val delta = deltaE2000(selectedFill, target)
        if (delta >= 3.0) out += "D11 pill: deltaE ${"%.1f".format(delta)} vs <3 of the nav indicator"
    }
    return out
}

fun iconDiameterFailures(diameterFraction: Double): List<String> {
    val expected = 66.0 / 108.0
    return if (abs(diameterFraction - expected) <= 3.0 / 432.0) emptyList()
    else listOf("D7 diameter fraction: ${"%.3f".format(diameterFraction)} vs ${"%.3f".format(expected)}")
}

fun meanChannelError(actual: Bitmap, expected: Bitmap): Double {
    val w = minOf(actual.width, expected.width)
    val h = minOf(actual.height, expected.height)
    var sum = 0.0
    var n = 0
    for (y in 0 until h) {
        for (x in 0 until w) {
            val a = actual.getPixel(x, y)
            if (AndroidColor.alpha(a) < 16) continue
            val b = expected.getPixel(x, y)
            sum += abs(AndroidColor.red(a) - AndroidColor.red(b))
            sum += abs(AndroidColor.green(a) - AndroidColor.green(b))
            sum += abs(AndroidColor.blue(a) - AndroidColor.blue(b))
            n += 3
        }
    }
    if (n == 0) return 255.0
    return sum / n
}

fun alphaBBox(bitmap: Bitmap): Box? {
    var minX = bitmap.width
    var maxX = 0
    var minY = bitmap.height
    var maxY = 0
    for (y in 0 until bitmap.height) {
        for (x in 0 until bitmap.width) {
            if (AndroidColor.alpha(bitmap.getPixel(x, y)) > 16) {
                if (x < minX) minX = x
                if (x + 1 > maxX) maxX = x + 1
                if (y < minY) minY = y
                if (y + 1 > maxY) maxY = y + 1
            }
        }
    }
    if (maxX <= minX || maxY <= minY) return null
    return Box("icon", minX.toFloat(), minY.toFloat(), maxX.toFloat(), maxY.toFloat())
}

private fun xmlDrawable(xml: String, tag: String): String {
    val match = Regex("""<$tag[^>]*android:drawable="([^"]+)"""").find(xml) ?: return ""
    return match.groupValues[1]
}

private fun colorHex(resRoot: File, reference: String): String {
    if (!reference.startsWith("@color/")) return ""
    val name = reference.removePrefix("@color/")
    val files = listOf(File(resRoot, "values/colors.xml"), File(resRoot, "values-night/colors.xml"))
    for (file in files) {
        if (!file.isFile) continue
        val match = Regex("""<color\s+name="$name">#([0-9A-Fa-f]{6,8})</color>""").find(file.readText())
        if (match != null) return match.groupValues[1].takeLast(6)
    }
    return ""
}

/**
 * BitmapFactory without Robolectric native graphics returns an empty bitmap for this
 * 16-million-colour RGBA file. Read the PNG in the test instead.
 */
internal fun decodeDesignPng(file: File): Bitmap {
    val data = file.readBytes()
    require(data.size > 8 && data[0] == 0x89.toByte() && data[1] == 0x50.toByte()) { "not a png: ${file.path}" }
    var index = 8
    var width = 0
    var height = 0
    var bitDepth = 0
    var colorType = 0
    val idat = java.io.ByteArrayOutputStream()
    while (index + 8 <= data.size) {
        val length = readBeInt(data, index)
        val type = String(data, index + 4, 4, Charsets.US_ASCII)
        val start = index + 8
        when (type) {
            "IHDR" -> {
                width = readBeInt(data, start)
                height = readBeInt(data, start + 4)
                bitDepth = data[start + 8].toInt() and 0xff
                colorType = data[start + 9].toInt() and 0xff
                val interlace = data[start + 12].toInt() and 0xff
                require(bitDepth == 8 && interlace == 0 && (colorType == 2 || colorType == 6)) {
                    "png $bitDepth/$colorType interlace $interlace"
                }
            }
            "IDAT" -> idat.write(data, start, length)
            "IEND" -> break
        }
        index = start + length + 4
    }
    val channels = if (colorType == 6) 4 else 3
    val inflater = java.util.zip.Inflater()
    inflater.setInput(idat.toByteArray())
    val raw = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (!inflater.finished()) {
        val count = inflater.inflate(buffer)
        if (count == 0) break
        raw.write(buffer, 0, count)
    }
    inflater.end()
    val inflated = raw.toByteArray()
    val stride = width * channels
    val rows = Array(height) { ByteArray(stride) }
    var cursor = 0
    val previous = ByteArray(stride)
    for (y in 0 until height) {
        val filter = inflated[cursor].toInt() and 0xff
        cursor += 1
        val row = inflated.copyOfRange(cursor, cursor + stride)
        cursor += stride
        unfilterPng(filter, row, previous, channels)
        rows[y] = row
        row.copyInto(previous)
    }
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        val row = rows[y]
        for (x in 0 until width) {
            val at = x * channels
            val red = row[at].toInt() and 0xff
            val green = row[at + 1].toInt() and 0xff
            val blue = row[at + 2].toInt() and 0xff
            val alpha = if (channels == 4) row[at + 3].toInt() and 0xff else 255
            pixels[y * width + x] = (alpha shl 24) or (red shl 16) or (green shl 8) or blue
        }
    }
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    return bitmap
}

private fun readBeInt(data: ByteArray, at: Int): Int =
    ((data[at].toInt() and 0xff) shl 24) or
        ((data[at + 1].toInt() and 0xff) shl 16) or
        ((data[at + 2].toInt() and 0xff) shl 8) or
        (data[at + 3].toInt() and 0xff)

private fun unfilterPng(filter: Int, row: ByteArray, previous: ByteArray, bytesPerPixel: Int) {
    fun plain(value: Byte) = value.toInt() and 0xff
    when (filter) {
        0 -> Unit
        1 -> for (i in row.indices) {
            val left = if (i >= bytesPerPixel) plain(row[i - bytesPerPixel]) else 0
            row[i] = (plain(row[i]) + left).toByte()
        }
        2 -> for (i in row.indices) row[i] = (plain(row[i]) + plain(previous[i])).toByte()
        3 -> for (i in row.indices) {
            val left = if (i >= bytesPerPixel) plain(row[i - bytesPerPixel]) else 0
            row[i] = (plain(row[i]) + (left + plain(previous[i])) / 2).toByte()
        }
        4 -> for (i in row.indices) {
            val left = if (i >= bytesPerPixel) plain(row[i - bytesPerPixel]) else 0
            val up = plain(previous[i])
            val upLeft = if (i >= bytesPerPixel) plain(previous[i - bytesPerPixel]) else 0
            row[i] = (plain(row[i]) + paeth(left, up, upLeft)).toByte()
        }
        else -> error("png filter $filter")
    }
}

private fun paeth(left: Int, up: Int, upLeft: Int): Int {
    val estimate = left + up - upLeft
    val leftDistance = kotlin.math.abs(estimate - left)
    val upDistance = kotlin.math.abs(estimate - up)
    val diagonal = kotlin.math.abs(estimate - upLeft)
    return when {
        leftDistance <= upDistance && leftDistance <= diagonal -> left
        upDistance <= diagonal -> up
        else -> upLeft
    }
}

private fun sha256File(file: File): String {
    if (!file.isFile) return ""
    return java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
}

private fun bitmapFor(resRoot: File, reference: String, density: String): Bitmap? {
    if (reference.isEmpty()) return null
    val name = reference.substringAfter('/').substringBefore('.')
    val folder = File(resRoot, density)
    if (!folder.isDirectory) return null
    val file = folder.listFiles()?.firstOrNull { it.nameWithoutExtension == name && it.extension == "png" } ?: return null
    return android.graphics.BitmapFactory.decodeFile(file.path)
}

private fun scaleTo(source: Bitmap, width: Int, height: Int): Bitmap {
    val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    canvas.drawBitmap(source, null, android.graphics.Rect(0, 0, width, height), paint)
    return out
}

private fun cropToInk(bitmap: Bitmap, box: Box): Bitmap {
    val left = box.left.toInt().coerceIn(0, bitmap.width - 1)
    val top = box.top.toInt().coerceIn(0, bitmap.height - 1)
    val width = (box.right - box.left).toInt().coerceIn(1, bitmap.width - left)
    val height = (box.bottom - box.top).toInt().coerceIn(1, bitmap.height - top)
    return Bitmap.createBitmap(bitmap, left, top, width, height)
}

private fun packedRgb(color: Color): Int = AndroidColor.rgb(
    (color.red * 255).roundToInt().coerceIn(0, 255),
    (color.green * 255).roundToInt().coerceIn(0, 255),
    (color.blue * 255).roundToInt().coerceIn(0, 255),
)

private fun medianPacked(colors: List<Int>): Int {
    fun mid(channel: (Int) -> Int) = colors.map(channel).sorted()[colors.size / 2]
    return AndroidColor.rgb(mid(AndroidColor::red), mid(AndroidColor::green), mid(AndroidColor::blue))
}

private fun colorOf(packed: Int) = Color(AndroidColor.red(packed) / 255f, AndroidColor.green(packed) / 255f, AndroidColor.blue(packed) / 255f)

private fun hex(packed: Int) = "%02X%02X%02X".format(AndroidColor.red(packed), AndroidColor.green(packed), AndroidColor.blue(packed))
