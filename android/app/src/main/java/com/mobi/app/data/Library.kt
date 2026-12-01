package com.mobi.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** On-device library: novels the user saved or recently opened, mirroring the web app's
 *  localStorage library. Stored as JSON in SharedPreferences. */
object Library {
    private const val PREFS = "mobi_library"
    private const val KEY_SAVED = "saved"
    private const val KEY_RECENT = "recent"
    private const val KEY_LIKED = "liked"
    private const val RECENT_MAX = 24

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun toJson(n: Novel): JSONObject = JSONObject().apply {
        put("id", n.id)
        put("title", n.title)
        put("cover", n.cover ?: "")
        put("episodes", n.episodes)
        put("watch", n.watch)
        put("isEnd", n.isEnd)
        put("author", n.author)
        put("authorId", n.authorId ?: "")
        put("firstEpisodeId", n.firstEpisodeId ?: "")
        put("description", n.description)
    }

    private fun fromJson(o: JSONObject): Novel = Novel(
        id = o.optString("id"),
        title = o.optString("title"),
        cover = o.optString("cover").ifEmpty { null },
        episodes = o.optInt("episodes"),
        watch = o.optLong("watch"),
        isEnd = o.optBoolean("isEnd"),
        author = o.optString("author"),
        authorId = o.optString("authorId").ifEmpty { null },
        firstEpisodeId = o.optString("firstEpisodeId").ifEmpty { null },
        description = o.optString("description")
    )

    private fun readArray(ctx: Context, key: String): MutableList<Novel> {
        val out = ArrayList<Novel>()
        try {
            val arr = JSONArray(prefs(ctx).getString(key, "[]"))
            for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(fromJson(it)) }
        } catch (e: Exception) {
        }
        return out
    }

    private fun writeArray(ctx: Context, key: String, list: List<Novel>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        prefs(ctx).edit().putString(key, arr.toString()).apply()
    }

    // "Subscribed" on the home screen == saved titles (MangaToon keeps favorites client side;
    // there is no server favorites list endpoint, only a one way favorites/syncOfDevice upload).
    fun saved(ctx: Context): List<Novel> = readArray(ctx, KEY_SAVED)

    fun recent(ctx: Context): List<Novel> = readArray(ctx, KEY_RECENT)

    // "Liked" on the home screen. Server like is write only (no "my likes" list), so we mirror
    // each successful like locally, newest first.
    fun liked(ctx: Context): List<Novel> = readArray(ctx, KEY_LIKED)

    fun isLiked(ctx: Context, id: String): Boolean = liked(ctx).any { it.id == id }

    fun addLiked(ctx: Context, n: Novel) {
        val list = liked(ctx).toMutableList()
        list.removeAll { it.id == n.id }
        list.add(0, n)
        writeArray(ctx, KEY_LIKED, list)
    }

    fun clearLiked(ctx: Context) = prefs(ctx).edit().remove(KEY_LIKED).apply()

    fun isSaved(ctx: Context, id: String): Boolean = saved(ctx).any { it.id == id }

    fun toggleSave(ctx: Context, n: Novel): Boolean {
        val list = saved(ctx).toMutableList()
        val existed = list.removeAll { it.id == n.id }
        if (!existed) list.add(0, n)
        writeArray(ctx, KEY_SAVED, list)
        return !existed
    }

    fun rememberRead(ctx: Context, n: Novel) {
        val list = recent(ctx).toMutableList()
        list.removeAll { it.id == n.id }
        list.add(0, n)
        writeArray(ctx, KEY_RECENT, list.take(RECENT_MAX))
    }

    fun clearSaved(ctx: Context) = prefs(ctx).edit().remove(KEY_SAVED).apply()

    fun clearRecent(ctx: Context) = prefs(ctx).edit().remove(KEY_RECENT).apply()
}
