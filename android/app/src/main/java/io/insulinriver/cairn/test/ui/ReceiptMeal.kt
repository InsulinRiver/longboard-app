package io.insulinriver.cairn.test.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.aaps.openSavedAaps
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.UNREADABLE
import io.insulinriver.cairn.test.shadow.cardTitle
import io.insulinriver.cairn.test.shadow.countOf
import io.insulinriver.cairn.test.shadow.mealAnswers
import io.insulinriver.cairn.test.ui.theme.LongboardColors
import io.insulinriver.cairn.test.ui.theme.inkAlpha

/** One quiet line when the launch intent cannot start. Not a Settings prompt. */
internal const val AAPS_QUIET_MISS = "AAPS isn't on this phone."

private fun suggestedMealName(row: io.insulinriver.cairn.test.shadow.DecisionRow, lines: List<FoodLine>): Pair<String, String> {
    val from = try {
        org.json.JSONObject(row.detail).optString("from", "")
    } catch (_: Exception) {
        ""
    }
    val chain = io.insulinriver.cairn.test.shadow.chainOf(from).orEmpty()
    val label = chain.takeIf { it.isNotBlank() }?.let { io.insulinriver.cairn.test.shadow.chainLabel(it) }
    val item = lines.firstOrNull()?.name?.trim()?.take(48)?.takeIf { it.isNotBlank() }
    return (label ?: item ?: "") to chain
}

/**
 * Logs the meal first, then asks the caller to start the saved launcher intent.
 * A missing app leaves the log in place and returns one status line.
 */
internal fun confirmYes(log: () -> Unit, launch: () -> Boolean): String? {
    log()
    val opened = try {
        launch()
    } catch (_: Throwable) {
        false
    }
    return if (opened) null else AAPS_QUIET_MISS
}

internal data class MealTile(
    val emoji: String,
    val spoken: String,
    val grams: Int?,
    val size: String?,
    val description: String,
    val name: String,
)

/** Display emoji. Nutrition stays on the food line; this only picks a picture. */
internal fun mealMark(name: String): Pair<String, String> {
    val n = name.lowercase()
    fun has(vararg words: String) = words.any { it in n }
    return when {
        has("espresso", "coffee", "americano") -> "☕" to "coffee"
        has("cone", "sundae", "mcflurry", "ice cream") -> "🍦" to "ice cream"
        has("mccaf", "frapp", "shake", "soda", "drink") -> "🥤" to "drink"
        else -> "🍽️" to "food"
    }
}

/** S / M / L only when the parsed name already says the size. */
internal fun mealSizeGlyph(name: String): String? {
    val n = name.lowercase()
    return when {
        Regex("""\blarge\b""").containsMatchIn(n) -> "L"
        Regex("""\bmedium\b""").containsMatchIn(n) -> "M"
        Regex("""\bsmall\b""").containsMatchIn(n) -> "S"
        else -> null
    }
}

internal fun tileGrams(line: FoodLine, index: Int, answers: Map<String, Int>): Int? {
    if (line.rule == "zero_sugar_drink" || line.rule == "zero_sugar_drink_addon") return 0
    if (line.rule == "unknown_not_counted") return null
    val carbs = line.carbsG ?: return null
    val qty = line.qty.coerceAtLeast(1)
    val count = countOf(line, index, answers) ?: qty
    val total = carbs / qty.toDouble() * count.toDouble()
    val rounded = kotlin.math.round(total).toInt()
    if (kotlin.math.abs(total - rounded) > 0.05) return null
    return rounded
}

internal fun mealTiles(lines: List<FoodLine>, answers: Map<String, Int>): List<MealTile> =
    lines.mapIndexed { index, line ->
        val (emoji, spoken) = mealMark(line.name)
        val grams = tileGrams(line, index, answers)
        val shown = line.officialName?.takeIf { it.isNotBlank() } ?: line.name
        val description = if (grams == null) "$shown, not counted" else "$shown, $grams grams"
        MealTile(emoji, spoken, grams, mealSizeGlyph(line.name), description, shown)
    }

/** Sum of the lines that have an official gram number. Null when none do. */
internal fun officialGrams(tiles: List<MealTile>): Int? {
    val counted = tiles.mapNotNull { it.grams }
    if (counted.isEmpty()) return null
    return counted.sum()
}

internal fun spokenList(words: List<String>): String = when (words.size) {
    0 -> ""
    1 -> words[0]
    2 -> "${words[0]} and ${words[1]}"
    else -> words.dropLast(1).joinToString(", ") + " and " + words.last()
}

/** Tests may supply a color emoji family. Production uses the platform emoji font. */
internal var emojiFamilyForTest: FontFamily? = null

/** Sizes on a 1080×2400 frame. Large type scales down only when the line would collide. */
private const val EMOJI_SP = 80f
private const val GRAMS_SP = 38f
private const val TOTAL_SP = 80f

@Composable
private fun fittedSp(preferred: Float, glyphs: Int, maxWidth: Dp, em: Float = 0.62f): TextUnit {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(0.5f)
    val room = maxWidth.value / (glyphs.coerceAtLeast(1) * em * scale)
    return room.coerceIn(18f, preferred).sp
}

@Composable
internal fun PictorialMeal(
    row: io.insulinriver.cairn.test.shadow.DecisionRow,
    lines: List<FoodLine>,
    onChoice: (String) -> Unit,
    onBack: () -> Unit,
    showTestPill: Boolean,
    logoRefresh: Int,
    onSaveThisMeal: (String, Int?, String) -> Unit = { _, _, _ -> },
    readOnly: Boolean = false,
) {
    val title = cardTitle(row)
    if (title == UNREADABLE) {
        UnreadableMeal(title)
        return
    }
    val tiles = mealTiles(lines, mealAnswers(row, lines))
    val uncounted = tiles.filter { it.grams == null }
    val total = officialGrams(tiles)
    val emojiFont = emojiFamilyForTest ?: FontFamily.Default
    var quiet by remember(row.id) { mutableStateOf<String?>(null) }
    val night = LongboardColors.NightIndigo
    val sky = LongboardColors.PaleSky
    val edge = inkAlpha(sky, 0.5f)
    Column(
        Modifier
            .fillMaxSize()
            .background(night)
            .windowInsetsPadding(
                WindowInsets.statusBars.union(WindowInsets.navigationBars).union(WindowInsets.displayCutout),
            )
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Text(
            "‹",
            color = sky,
            fontFamily = CairnSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 28.sp,
            modifier = Modifier
                .clickable(onClick = onBack)
                .semantics { contentDescription = "Back" }
                .testTag("nav-back")
                .padding(8.dp),
        )
        Box(Modifier.fillMaxWidth().height(72.dp)) {
            if (showTestPill) {
                Text(
                    "TEST",
                    color = sky,
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .border(1.dp, sky, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            Box(Modifier.align(Alignment.Center).fillMaxWidth()) {
                ReceiptMark(row, logoRefresh, 72.dp, LongboardColors.PaleSky, showName = true)
            }
        }
        Spacer(Modifier.weight(0.7f))
        if (tiles.isNotEmpty()) {
            TileRow(tiles, emojiFont, edge, Modifier)
        }
        Spacer(Modifier.weight(1.4f))
        if (total != null || uncounted.isNotEmpty()) {
            TotalRow(total, uncounted, emojiFont, Modifier)
        }
        if (uncounted.isNotEmpty()) {
            val spoken = "Count ${spokenList(uncounted.map { it.spoken })} yourself"
            val visible = "Count ${uncounted.joinToString(" ") { it.emoji }} yourself"
            Text(
                visible,
                color = LongboardColors.Mist,
                fontFamily = CairnSans,
                fontSize = 22.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .semantics { contentDescription = spoken },
            )
        }
        Spacer(Modifier.weight(1.9f))
        if (!readOnly) {
            val context = LocalContext.current
            Text(
                "Open AAPS?",
                color = sky,
                fontFamily = CairnSans,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MealChoice("No", filled = false, Modifier.weight(1f)) { onChoice("no") }
                MealChoice("Yes", filled = true, Modifier.weight(1f)) {
                    quiet = confirmYes(
                        log = { onChoice("yes") },
                        launch = { openSavedAaps(context) },
                    )
                }
            }
            if (quiet != null) {
                Text(
                    quiet!!,
                    color = LongboardColors.Mist,
                    fontFamily = CairnSans,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            val (suggested, chainId) = suggestedMealName(row, lines)
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .border(2.dp, sky, RoundedCornerShape(16.dp))
                    .clickable { onSaveThisMeal(suggested, total, chainId) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Save this meal",
                    color = sky,
                    fontFamily = CairnSans,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun UnreadableMeal(sentence: String) {
    Column(
        Modifier
            .fillMaxSize()
            .background(LongboardColors.NightIndigo)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            sentence,
            color = LongboardColors.PaleSky,
            fontFamily = CairnSans,
            fontSize = 22.sp,
        )
    }
}

@Composable
private fun TileRow(tiles: List<MealTile>, emojiFont: FontFamily, edge: Color, modifier: Modifier) {
    if (tiles.size <= 3) {
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tiles.forEach { tile -> MealTileCard(tile, emojiFont, edge, Modifier.weight(1f)) }
        }
    } else {
        Row(
            modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tiles.forEach { tile -> MealTileCard(tile, emojiFont, edge, Modifier.width(120.dp)) }
        }
    }
}

@Composable
private fun MealTileCard(tile: MealTile, emojiFont: FontFamily, edge: Color, modifier: Modifier) {
    val uncounted = tile.grams == null
    val shape = RoundedCornerShape(20.dp)
    val stroke = if (uncounted) LongboardColors.UncountedOrange else edge
    val width = if (uncounted) 2.dp else 1.5.dp
    Column(
        modifier
            .heightIn(min = 240.dp)
            .border(width, stroke, shape)
            .background(LongboardColors.Dusk, shape)
            .padding(vertical = 12.dp, horizontal = 4.dp)
            .testTag(if (uncounted) "uncounted-tile" else "counted-tile")
            .semantics { contentDescription = tile.description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val emojiSize = fittedSp(EMOJI_SP, glyphs = 1, maxWidth = maxWidth * 0.86f, em = 1.05f)
            val emojiDp = with(LocalDensity.current) { emojiSize.toDp() }
            Box(Modifier.size(emojiDp * 1.35f), contentAlignment = Alignment.Center) {
                Text(
                    tile.emoji,
                    color = LongboardColors.PaleSky,
                    fontFamily = emojiFont,
                    fontSize = emojiSize,
                    lineHeight = emojiSize,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (tile.size != null) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .size(24.dp)
                        .background(LongboardColors.PaleSky, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        tile.size,
                        color = LongboardColors.NightIndigo,
                        fontFamily = CairnSans,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        BoxWithConstraints {
            val label = if (uncounted) "?" else "${tile.grams} g"
            Text(
                label,
                color = if (uncounted) LongboardColors.UncountedOrange else LongboardColors.PaleSky,
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = fittedSp(GRAMS_SP, glyphs = label.length, maxWidth = maxWidth),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            tile.name,
            color = LongboardColors.PaleSky,
            fontFamily = CairnSans,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
        )
    }
}

@Composable
private fun TotalRow(total: Int?, uncounted: List<MealTile>, emojiFont: FontFamily, modifier: Modifier) {
    val spoken = when {
        total != null && uncounted.isNotEmpty() -> "$total grams plus uncounted ${spokenList(uncounted.map { it.spoken })}"
        total != null -> "$total grams"
        else -> "uncounted ${spokenList(uncounted.map { it.spoken })}"
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val cluster = if (uncounted.isEmpty()) 0.dp else 68.dp + 28.dp
        val label = if (total != null) "$total g" else ""
        val totalSize = fittedSp(TOTAL_SP, glyphs = label.length.coerceAtLeast(1), maxWidth = maxWidth - cluster)
        val plusSize = fittedSp(56f, glyphs = 1, maxWidth = 48.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = spoken }
                .testTag("meal-total"),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
        if (total != null) {
            Text(
                label,
                color = LongboardColors.PaleSky,
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = totalSize,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (total != null && uncounted.isNotEmpty()) {
            Text(
                " + ",
                color = LongboardColors.PaleSky,
                fontFamily = CairnSans,
                fontWeight = FontWeight.Bold,
                fontSize = plusSize,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (uncounted.isNotEmpty()) {
            uncounted.forEach { tile ->
                Box(
                    Modifier
                        .padding(horizontal = 2.dp)
                        .size(68.dp)
                        .border(2.dp, LongboardColors.UncountedOrange, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        tile.emoji,
                        color = LongboardColors.PaleSky,
                        fontFamily = emojiFont,
                        fontSize = 40.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(LongboardColors.UncountedOrange),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "?",
                            color = LongboardColors.NightIndigo,
                            fontFamily = CairnSans,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun MealChoice(label: String, filled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val fill = if (filled) LongboardColors.PaleSky else Color.Transparent
    val ink = if (filled) LongboardColors.NightIndigo else LongboardColors.PaleSky
    Box(
        modifier
            .height(76.dp)
            .then(if (filled) Modifier.background(fill, shape) else Modifier.border(2.dp, LongboardColors.PaleSky, shape))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = ink,
            fontFamily = CairnSans,
            fontWeight = FontWeight.Bold,
            fontSize = 30.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
