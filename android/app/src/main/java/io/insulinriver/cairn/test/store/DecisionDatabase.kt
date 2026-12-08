package io.insulinriver.cairn.test.store

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.insulinriver.cairn.test.shadow.DecisionRow
import io.insulinriver.cairn.test.shadow.DecisionSql
import io.insulinriver.cairn.test.shadow.UsualRow
import io.insulinriver.cairn.test.shadow.decisionArgs
import io.insulinriver.cairn.test.shadow.decisionFrom

/** On-device record of gate decisions, usual meals, and typed settings. */
class DecisionDatabase(context: Context) : SQLiteOpenHelper(context.applicationContext, "cairn.db", null, 4) {
    private val app = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(DecisionSql.CREATE_DECISION)
        db.execSQL(DecisionSql.CREATE_USUAL)
        db.execSQL(DecisionSql.CREATE_KV)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL(DecisionSql.ALTER_DECISION_DISMISSED)
        if (oldVersion < 3) db.execSQL(DecisionSql.ALTER_DECISION_UNCOUNTED)
        if (oldVersion < 4) {
            db.execSQL(DecisionSql.ALTER_USUAL_MEAL_TIME)
            db.execSQL(DecisionSql.ALTER_USUAL_CARBS)
            db.execSQL(DecisionSql.ALTER_USUAL_PHOTO)
        }
    }

    fun decisions(): List<DecisionRow> = readableDatabase.rawQuery(DecisionSql.SELECT_DECISION, null).use { c ->
        val out = mutableListOf<DecisionRow>()
        while (c.moveToNext()) out += decisionFrom((0 until c.columnCount).map { c.getString(it) })
        out
    }

    fun upsert(row: DecisionRow) {
        writableDatabase.compileStatement(DecisionSql.INSERT_DECISION.trim()).use { stmt ->
            decisionArgs(row).forEachIndexed { i, value ->
                val n = i + 1
                when (value) {
                    null -> stmt.bindNull(n)
                    is Int -> stmt.bindLong(n, value.toLong())
                    else -> stmt.bindString(n, value.toString())
                }
            }
            stmt.executeInsert()
        }
    }

    fun usuals(): List<UsualRow> = readableDatabase.rawQuery(DecisionSql.SELECT_USUAL, null).use { c ->
        val out = mutableListOf<UsualRow>()
        while (c.moveToNext()) out += usualFrom(c)
        out
    }

    fun saveUsual(row: UsualRow) {
        writableDatabase.compileStatement(DecisionSql.INSERT_USUAL.trim()).use { stmt ->
            stmt.bindString(1, row.id)
            stmt.bindString(2, row.name)
            stmt.bindString(3, row.chain)
            stmt.bindString(4, row.signature)
            stmt.bindString(5, row.savedAt)
            if (row.mealTime == null) stmt.bindNull(6) else stmt.bindString(6, row.mealTime)
            if (row.carbGrams == null) stmt.bindNull(7) else stmt.bindLong(7, row.carbGrams.toLong())
            if (row.photoPath == null) stmt.bindNull(8) else stmt.bindString(8, row.photoPath)
            stmt.executeInsert()
        }
    }

    fun deleteUsual(id: String) {
        val photo = usuals().firstOrNull { it.id == id }?.photoPath
        writableDatabase.compileStatement(DecisionSql.DELETE_USUAL).use { stmt ->
            stmt.bindString(1, id)
            stmt.executeUpdateDelete()
        }
        SavedMealPhotos.delete(app, photo)
    }

    fun get(key: String): String? = readableDatabase.rawQuery(DecisionSql.SELECT_KV, arrayOf(key)).use { c ->
        if (!c.moveToFirst()) null else c.getString(0)
    }

    fun put(key: String, value: String?) {
        val db = writableDatabase
        if (value == null) {
            db.delete("kv", "k = ?", arrayOf(key))
        } else {
            db.compileStatement(DecisionSql.UPSERT_KV).use { stmt ->
                stmt.bindString(1, key)
                stmt.bindString(2, value)
                stmt.executeInsert()
            }
        }
    }
}

private fun usualFrom(cursor: Cursor): UsualRow {
    val gramsIndex = cursor.getColumnIndex("carb_grams")
    val grams = if (gramsIndex < 0 || cursor.isNull(gramsIndex)) null else cursor.getInt(gramsIndex)
    return UsualRow(
        id = cursor.getString(cursor.getColumnIndex("id")),
        name = cursor.getString(cursor.getColumnIndex("name")),
        chain = cursor.getString(cursor.getColumnIndex("chain")),
        signature = cursor.getString(cursor.getColumnIndex("signature")),
        savedAt = cursor.getString(cursor.getColumnIndex("saved_at")),
        mealTime = optionalString(cursor, "meal_time"),
        carbGrams = grams,
        photoPath = optionalString(cursor, "photo_path"),
    )
}

private fun optionalString(cursor: Cursor, name: String): String? {
    val index = cursor.getColumnIndex(name)
    if (index < 0 || cursor.isNull(index)) return null
    return cursor.getString(index)?.takeIf { it.isNotEmpty() }
}
