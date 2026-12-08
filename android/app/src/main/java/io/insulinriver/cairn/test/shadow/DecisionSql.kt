package io.insulinriver.cairn.test.shadow

/**
 * The on-device record. The same statements are used by the phone database and by the replay test.
 * There is no token column.
 */
object DecisionSql {
    const val CREATE_DECISION = """
        CREATE TABLE IF NOT EXISTS decision (
            id TEXT PRIMARY KEY NOT NULL,
            recorded_at TEXT NOT NULL,
            message_id TEXT NOT NULL,
            outcome TEXT NOT NULL,
            shown_as TEXT NOT NULL,
            rule TEXT NOT NULL,
            reason TEXT NOT NULL,
            question TEXT NOT NULL,
            answer TEXT,
            grams INTEGER,
            sources TEXT NOT NULL,
            handoff TEXT NOT NULL,
            detail TEXT NOT NULL,
            dismissed_at TEXT,
            uncounted TEXT
        )
    """

    const val CREATE_USUAL = """
        CREATE TABLE IF NOT EXISTS usual (
            id TEXT PRIMARY KEY NOT NULL,
            name TEXT NOT NULL,
            chain TEXT NOT NULL,
            signature TEXT NOT NULL,
            saved_at TEXT NOT NULL,
            meal_time TEXT,
            carb_grams INTEGER,
            photo_path TEXT
        )
    """

    const val CREATE_KV = """
        CREATE TABLE IF NOT EXISTS kv (
            k TEXT PRIMARY KEY NOT NULL,
            v TEXT NOT NULL
        )
    """

    const val INSERT_DECISION = """
        INSERT OR REPLACE INTO decision
        (id, recorded_at, message_id, outcome, shown_as, rule, reason, question, answer, grams, sources, handoff, detail, dismissed_at, uncounted)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    """

    const val SELECT_DECISION = """
        SELECT id, recorded_at, message_id, outcome, shown_as, rule, reason, question, answer, grams, sources, handoff, detail, dismissed_at, uncounted
        FROM decision ORDER BY recorded_at ASC, id ASC
    """

    const val INSERT_USUAL = """
        INSERT OR REPLACE INTO usual (id, name, chain, signature, saved_at, meal_time, carb_grams, photo_path) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
    """

    const val SELECT_USUAL = "SELECT id, name, chain, signature, saved_at, meal_time, carb_grams, photo_path FROM usual ORDER BY saved_at DESC"

    const val DELETE_USUAL = "DELETE FROM usual WHERE id = ?"

    const val ALTER_USUAL_MEAL_TIME = "ALTER TABLE usual ADD COLUMN meal_time TEXT"

    const val ALTER_USUAL_CARBS = "ALTER TABLE usual ADD COLUMN carb_grams INTEGER"

    const val ALTER_USUAL_PHOTO = "ALTER TABLE usual ADD COLUMN photo_path TEXT"

    const val UPSERT_KV = "INSERT OR REPLACE INTO kv (k, v) VALUES (?, ?)"

    const val SELECT_KV = "SELECT v FROM kv WHERE k = ?"

    const val ALTER_DECISION_DISMISSED = "ALTER TABLE decision ADD COLUMN dismissed_at TEXT"

    const val ALTER_DECISION_UNCOUNTED = "ALTER TABLE decision ADD COLUMN uncounted TEXT"
}

data class DecisionRow(
    val id: String,
    val recordedAt: String,
    val messageId: String,
    val outcome: String,
    val shownAs: String,
    val rule: String,
    val reason: String,
    val question: String,
    val answer: String?,
    val grams: Int?,
    val sources: String,
    val handoff: String,
    val detail: String,
    val dismissedAt: String? = null,
    val uncounted: String? = null,
)

data class UsualRow(
    val id: String,
    val name: String,
    val chain: String,
    val signature: String,
    val savedAt: String,
    val mealTime: String? = null,
    val carbGrams: Int? = null,
    val photoPath: String? = null,
)

fun decisionArgs(row: DecisionRow): List<Any?> = listOf(
    row.id, row.recordedAt, row.messageId, row.outcome, row.shownAs, row.rule, row.reason,
    row.question, row.answer, row.grams, row.sources, row.handoff, row.detail, row.dismissedAt, row.uncounted,
)

fun decisionFrom(values: List<String?>): DecisionRow = DecisionRow(
    id = values[0] ?: "",
    recordedAt = values[1] ?: "",
    messageId = values[2] ?: "",
    outcome = values[3] ?: "",
    shownAs = values[4] ?: "",
    rule = values[5] ?: "",
    reason = values[6] ?: "",
    question = values[7] ?: "",
    answer = values[8],
    grams = values[9]?.toIntOrNull(),
    sources = values[10] ?: "",
    handoff = values[11] ?: "",
    detail = values[12] ?: "",
    dismissedAt = values.getOrNull(13),
    uncounted = values.getOrNull(14),
)

fun schemaHasNoSecretColumn(): Boolean {
    val sql = DecisionSql.CREATE_DECISION + DecisionSql.CREATE_USUAL + DecisionSql.CREATE_KV
    val lower = sql.lowercase()
    return !lower.contains("token") && !lower.contains("secret") && !lower.contains("password")
}
