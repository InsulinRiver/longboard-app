package io.insulinriver.cairn.test.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.insulinriver.cairn.test.R
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.FoodLine
import io.insulinriver.cairn.test.shadow.merchantFromDetail
import io.insulinriver.cairn.test.shadow.orderClock
import io.insulinriver.cairn.test.ui.theme.longboardDark
import io.insulinriver.cairn.test.ui.theme.v2Action
import io.insulinriver.cairn.test.ui.theme.v2Body
import io.insulinriver.cairn.test.ui.theme.v2Card
import io.insulinriver.cairn.test.ui.theme.v2CardEdge
import io.insulinriver.cairn.test.ui.theme.v2Meta
import io.insulinriver.cairn.test.ui.theme.v2OpenEdge

fun v2ActionTitle(row: DecisionRow): String {
    val shown = row.shownAs.uppercase()
    if (shown == "ASK") return "Asked"
    if (shown == "SKIP" || row.rule == "under_skip_floor" || row.rule == "inform_with_unknown") return "Stayed quiet"
    if (row.grams != null && (row.rule == "all_official" || shown == "INFORM")) return "Showed a total"
    if (shown == "INFORM" && row.rule == "all_official") return "Showed a total"
    return "Stayed quiet"
}

fun couldntCountEntries(lines: List<FoodLine>, saved: String?): List<String> {
    val fromLines = lines.filter { it.rule == "unknown_not_counted" }.map { it.name }.distinct()
    if (fromLines.isNotEmpty()) return fromLines
    if (lines.isNotEmpty()) return listOf("Nothing left out.")
    return when (saved) {
        null -> listOf("Longboard did not save this list for this older receipt.")
        "*" -> listOf("No items Longboard could name from this receipt.")
        "" -> listOf("Nothing left out.")
        else -> saved.split('\n').filter { it.isNotBlank() }
    }
}

fun decisionPending(row: DecisionRow): Boolean =
    (row.shownAs.equals("ASK", ignoreCase = true) && row.answer.isNullOrBlank()) || row.handoff == "open"

fun vendorTime(place: String?, clock: String?): String {
    val who = place?.takeIf { it.isNotBlank() } ?: "Place not on the receipt"
    val whenText = clock?.takeIf { it.isNotBlank() }?.replace(' ', '\u00A0') ?: "Time unknown"
    return "$who · $whenText"
}

/**
 * One Why card. Identical rule, reason, shown-as, and answer collapse into one group
 * so a run of unreadable receipts is not the same card repeated. Newest row stays first.
 * Rows are not removed from the list the caller stored.
 */
data class WhyDisplayGroup(val rows: List<DecisionRow>)

fun whyGroupKey(row: DecisionRow): String {
    val answer = row.answer?.trim().orEmpty()
    return listOf(row.shownAs.uppercase(), row.rule, row.reason, answer).joinToString("\u0000")
}

fun whyDisplayGroups(rows: List<DecisionRow>): List<WhyDisplayGroup> {
    val pending = rows.toMutableList()
    val groups = ArrayList<WhyDisplayGroup>()
    while (pending.isNotEmpty()) {
        val first = pending.removeAt(0)
        val key = whyGroupKey(first)
        val mates = pending.filter { whyGroupKey(it) == key }
        pending.removeAll(mates)
        groups += WhyDisplayGroup(listOf(first) + mates)
    }
    return groups
}

fun whyVendorLines(rows: List<DecisionRow>): List<String> {
    val seen = LinkedHashSet<String>()
    rows.forEach { row -> seen += vendorTime(merchantFromDetail(row), orderClock(row)) }
    return seen.toList()
}

@Composable
fun Pintail() {
    Image(
        painterResource(R.drawable.lb_header_pintail),
        contentDescription = null,
        modifier = Modifier.size(40.dp),
        contentScale = ContentScale.Fit,
    )
}

@Composable
fun CouldntCountBlock(lines: List<FoodLine>, saved: String?, compact: Boolean = false) {
    val dark = longboardDark()
    val entries = couldntCountEntries(lines, saved)
    val heading = if (compact) 14.sp else 18.sp
    val body = if (compact) 14.sp else 24.sp
    val line = if (compact) 18.sp else 30.sp
    Text("Couldn't count", color = v2Meta(dark), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = heading, lineHeight = line)
    entries.forEach { name ->
        Text(name, color = v2Body(dark), fontFamily = CairnSans, fontWeight = FontWeight.SemiBold, fontSize = body, lineHeight = line)
    }
}

@Composable
fun ConfidenceSlot() {
    Spacer(Modifier.height(0.dp).testTag("confidence-slot"))
}

@Composable
fun V2Card(
    openQuestion: Boolean,
    modifier: Modifier = Modifier,
    speech: String = "",
    content: @Composable () -> Unit,
) {
    val dark = longboardDark()
    val edge = if (openQuestion) v2OpenEdge(dark) else v2CardEdge(dark)
    val width = if (openQuestion) 3.dp else 1.5.dp
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .border(width, edge, shape)
            .background(v2Card(dark), shape)
            .then(if (speech.isNotBlank()) Modifier.semantics { contentDescription = speech } else Modifier)
            .padding(20.dp)
            .testTag(if (openQuestion) "open-question" else "decision-card"),
    ) { content() }
}

@Composable
fun ActionTitle(text: String) {
    val dark = longboardDark()
    Text(text, color = v2Action(dark), fontFamily = CairnSans, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 30.sp)
}

/**
 * Decorative field. Hidden while a decision is waiting, and hidden when the slot is under 108 dp.
 */
@Composable
fun FacetField(pending: Boolean, modifier: Modifier = Modifier) {
    if (pending) return
    BoxWithConstraints(modifier) {
        if (maxHeight < 108.dp) return@BoxWithConstraints
        val drawn = (maxHeight * 0.4f).coerceAtLeast(96.dp).coerceAtMost(maxHeight - 12.dp)
        val id = when {
            drawn < 110.dp -> R.drawable.facet_field_96
            drawn < 140.dp -> R.drawable.facet_field_120
            drawn < 180.dp -> R.drawable.facet_field_160
            drawn < 220.dp -> R.drawable.facet_field_200
            else -> R.drawable.facet_field_240
        }
        Box(Modifier.fillMaxWidth().height(maxHeight), contentAlignment = Alignment.BottomCenter) {
            Image(
                painterResource(id),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(drawn)
                    .testTag("facet-field")
                    .semantics { },
                contentScale = ContentScale.FillWidth,
                alignment = Alignment.BottomCenter,
            )
        }
    }
}

@Composable
fun ScreenTitle(text: String) {
    val dark = longboardDark()
    Text(
        text,
        color = v2Body(dark),
        fontFamily = CairnSans,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        overflow = TextOverflow.Clip,
    )
}
