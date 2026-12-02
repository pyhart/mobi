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

    // Copy toon_im_db (+wal/+shm) out of MangaToon's private dir (root cp, then chmod so our
    // uid can read). The copy runs inside the ONE persistent RootShell, so the grabber's
    // once-a-second reads do not each spawn a new su process and trigger a grant toast.
    private fun pull(ctx: Context): File? {
        val dir = File(ctx.filesDir, "imcache").apply { mkdirs() }
        val sb = StringBuilder()
        for (name in parts) {
            sb.append("cp -f $SRC_DIR/$name ${dir.absolutePath}/$name 2>/dev/null; ")
        }
        sb.append("chmod 666 ${dir.absolutePath}/$DB* 2>/dev/null")
        return try {
            if (!RootShell.run(sb.toString())) return null
            val main = File(dir, DB)
            if (main.exists() && main.length() > 0) main else null
        } catch (e: Exception) {
            null
        }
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

    // DM conversation ids look like sc_<uidA>_<uidB>; the peer is whichever uid is not mine.
    private fun dmPeerAvatar(convId: String, me: Long, users: Map<Long, String>): String {
        val nums = Regex("\\d+").findAll(convId).mapNotNull { it.value.toLongOrNull() }.filter { it > 0 }.toList()
        val peer = nums.firstOrNull { it != me } ?: return ""
        return users[peer] ?: ""
    }

    fun conversations(ctx: Context): List<ChatSummary>? {
        val db = open(ctx) ?: run { available = false; return null }
        available = true
        return try {
            // Peer avatars for one-to-one chats: im_conversation.imageUrl is usually the group
            // icon and may be blank for a DM, so fall back to the other user's avatar.
            val userImg = HashMap<Long, String>()
            db.rawQuery("SELECT userId, imageUrl FROM im_user", null).use { c ->
                while (c.moveToNext()) userImg[c.getLong(0)] = c.getString(1) ?: ""
            }
            val out = ArrayList<ChatSummary>()
            // Join the latest message so the preview is the real last line, not the group's
            // standing description. lastType=7 is a gift box; show a friendly label for it.
            db.rawQuery(
                "SELECT c.id, c.type, c.title, c.unreadCount, c.date, " +
                    "m.title AS lastText, m.type AS lastType, m.createAt AS lastAt, " +
                    "c.imageUrl, c.belongsTo " +
                    "FROM im_conversation c " +
                    "LEFT JOIN im_message m ON m.conversationId = c.id AND m.messageId = c.latestMessageId " +
                    "ORDER BY c.date DESC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val convId = c.getString(0) ?: ""
                    val type = c.getInt(1)
                    val lastType = c.getInt(6)
                    val rawLast = c.getString(5) ?: ""
                    val last = if (lastType == 7) "Sent a gift box" else rawLast
                    val lastAt = c.getLong(7)
                    val convDate = c.getLong(4)
                    val img = (c.getString(8) ?: "").ifBlank {
                        if (type == 5) dmPeerAvatar(convId, c.getLong(9), userImg) else ""
                    }
                    out.add(
                        ChatSummary(
                            conversationId = convId,
                            name = c.getString(2) ?: "",
                            lastText = last,
                            time = stamp(if (lastAt > 0) lastAt else convDate),
                            unread = c.getInt(3),
                            isGroup = type == 6,
                            kind = kindOf(type),
                            image = img.ifBlank { null }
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
                    val extra = c.getString(5)
                    out.add(
                        ChatMessage(
                            id = c.getLong(0),
                            fromMe = owner != 0L && sender == owner,
                            author = names[sender] ?: "",
                            text = c.getString(4) ?: "",
                            time = stamp(c.getLong(2)),
                            boxId = boxId(type, extra),
                            type = type,
                            imageUrl = extraStr(extra, "image_url", "imageUrl"),
                            audioUrl = extraStr(extra, "media_url", "mediaUrl", "audio_url"),
                            audioDuration = extraInt(extra, "media_duration", "duration")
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

    private fun boxId(type: Int, extraData: String?): String? = boxIdStr(extraData)

    // Image and voice urls are stored inside the message's extra_data JSON; read the first key present.
    private fun extraStr(extraData: String?, vararg keys: String): String? {
        if (extraData.isNullOrBlank()) return null
        return try {
            val o = JSONObject(extraData)
            for (k in keys) {
                val v = o.optString(k, "")
                if (v.isNotEmpty() && v != "null") return v
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun extraInt(extraData: String?, vararg keys: String): Int {
        if (extraData.isNullOrBlank()) return 0
        return try {
            val o = JSONObject(extraData)
            for (k in keys) {
                val v = o.optInt(k, 0)
                if (v > 0) return v
            }
            0
        } catch (e: Exception) {
            0
        }
    }

    // treasure_box_id may be a bare int OR a quoted string in extra_data; handle both.
    private fun boxIdStr(extraData: String?): String? {
        if (extraData.isNullOrBlank()) return null
        return try {
            val v = JSONObject(extraData).opt("treasure_box_id") ?: return null
            val s = v.toString()
            if (s.isEmpty() || s == "0" || s == "null") null else s
        } catch (e: Exception) {
            null
        }
    }

    /** A live gift box as stored by the MangaToon app in toon_im_db (type=7 message). */
    data class LiveBox(
        val boxId: String,
        val conversationId: String,
        val messageId: Long,
        val senderUid: Long,
        val createdAt: Long
    )

    /** Highest type=7 message id currently in the DB, used to seed the cursor so we skip
     *  historical boxes on startup. null = DB unavailable (no root / MangaToon not populating). */
    fun maxBoxMessageId(ctx: Context): Long? {
        val db = open(ctx) ?: run { available = false; return null }
        available = true
        return try {
            db.rawQuery("SELECT MAX(messageId) FROM im_message WHERE type = 7", null).use { c ->
                if (c.moveToNext()) c.getLong(0) else 0L
            }
        } catch (e: Exception) {
            null
        } finally {
            db.close()
        }
    }

    /** type=7 boxes with messageId > sinceMessageId, oldest first. Own-account boxes
     *  (senderUid == myUid) are skipped. null = DB unavailable. */
    fun newBoxes(ctx: Context, sinceMessageId: Long, myUid: Long): List<LiveBox>? {
        val db = open(ctx) ?: run { available = false; return null }
        available = true
        return try {
            val out = ArrayList<LiveBox>()
            db.rawQuery(
                "SELECT messageId, conversationId, createAt, senderUid, extraData FROM im_message " +
                    "WHERE type = 7 AND messageId > ? ORDER BY messageId ASC",
                arrayOf(sinceMessageId.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    val mid = c.getLong(0)
                    val conv = c.getString(1) ?: continue
                    val created = c.getLong(2)
                    val sender = c.getLong(3)
                    if (myUid != 0L && sender == myUid) continue
                    val box = boxIdStr(c.getString(4)) ?: continue
                    out.add(LiveBox(box, conv, mid, sender, created))
                }
            }
            out
        } catch (e: Exception) {
            null
        } finally {
            db.close()
        }
    }
}
