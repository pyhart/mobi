package com.mobi.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object RootDb {
    private const val SRC_DIR = "/data/data/mobi.mangatoon.comics.aphone/databases"
    private const val DB = "toon_im_db"
    private val parts = listOf(DB, "$DB-wal", "$DB-shm")
    private val clock = SimpleDateFormat("HH:mm", Locale.US)
    private val day = SimpleDateFormat("dd MMM", Locale.US)

    @Volatile var available: Boolean = false
        private set

    private fun pull(ctx: Context): File? {
        var ok = false
        for (name in parts) {
            val dst = File(ctx.filesDir, name)
            try {
                val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "cat $SRC_DIR/$name"))
                dst.outputStream().use { out -> p.inputStream.copyTo(out) }
                val code = p.waitFor()
                if (name == DB && code == 0 && dst.length() > 0) ok = true
            } catch (e: Exception) {
                return null
            }
        }
        val main = File(ctx.filesDir, DB)
        return if (ok && main.exists()) main else null
    }

    private fun open(ctx: Context): SQLiteDatabase? {
        val file = pull(ctx) ?: return null
        return try {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        } catch (e: Exception) {
            try {
                SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            } catch (e2: Exception) {
                null
            }
        }
    }

    private fun stamp(sec: Long): String {
        if (sec <= 0) return ""
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = sec * 1000 }
        val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) clock.format(Date(sec * 1000)) else day.format(Date(sec * 1000))
    }

    private fun kindOf(type: Int): String = when (type) {
        6 -> "group"
        5 -> "dm"
        else -> "system"
    }

    fun conversations(ctx: Context): List<ChatSummary>? {
        val db = open(ctx) ?: run { available = false; return null }
        available = true
        return try {
            val out = ArrayList<ChatSummary>()
            db.rawQuery(
                "SELECT id, type, title, description, date, unreadCount FROM im_conversation ORDER BY date DESC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val type = c.getInt(1)
                    out.add(
                        ChatSummary(
                            conversationId = c.getString(0) ?: "",
                            name = c.getString(2) ?: "",
                            lastText = c.getString(3) ?: "",
                            time = stamp(c.getLong(4)),
                            unread = c.getInt(5),
                            isGroup = type == 6,
                            kind = kindOf(type)
                        )
                    )
                }
            }
            out
        } catch (e: Exception) {
            null
        } finally {
            db.close()
        }
    }

    fun messages(ctx: Context, conversationId: String): List<ChatMessage>? {
        val db = open(ctx) ?: run { available = false; return null }
        available = true
        return try {
            val names = HashMap<Long, String>()
            db.rawQuery("SELECT userId, nickname FROM im_user", null).use { c ->
                while (c.moveToNext()) names[c.getLong(0)] = c.getString(1) ?: ""
            }
            var owner = 0L
            db.rawQuery("SELECT belongsTo FROM im_conversation LIMIT 1", null).use { c ->
                if (c.moveToNext()) owner = c.getLong(0)
            }
            val out = ArrayList<ChatMessage>()
            db.rawQuery(
                "SELECT messageId, senderUid, createAt, type, title, extraData FROM im_message WHERE conversationId = ? ORDER BY createAt ASC",
                arrayOf(conversationId)
            ).use { c ->
                while (c.moveToNext()) {
                    val sender = c.getLong(1)
                    val type = c.getInt(3)
                    out.add(
                        ChatMessage(
                            id = c.getLong(0),
                            fromMe = owner != 0L && sender == owner,
                            author = names[sender] ?: "",
                            text = c.getString(4) ?: "",
                            time = stamp(c.getLong(2)),
                            boxId = boxId(type, c.getString(5))
                        )
                    )
                }
            }
            out
        } catch (e: Exception) {
            null
        } finally {
            db.close()
        }
    }

    private fun boxId(type: Int, extraData: String?): String? {
        if (extraData.isNullOrBlank()) return null
        return try {
            val id = JSONObject(extraData).optLong("treasure_box_id", 0L)
            if (id > 0) id.toString() else null
        } catch (e: Exception) {
            null
        }
    }
}
