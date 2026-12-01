package com.mobi.app.net

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

object MtApi {

    data class LoginResult(val ok: Boolean, val token: String?, val message: String, val uid: String = "")

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun parse(body: String): JSONObject = try {
        JSONObject(body)
    } catch (e: Exception) {
        JSONObject()
    }

    private fun auth(token: String?): Map<String, String> =
        if (token.isNullOrEmpty()) emptyMap() else mapOf("_token" to token)

    fun login(mail: String, password: String): LoginResult {
        val body = "mail=${enc(mail)}&password=${enc(password)}&type=2"
        val r = Mt.call("/api/users/loginEmail", emptyMap(), body)
        val j = parse(r.body)
        val token = j.optString("access_token", "")
        val ok = j.optString("status") == "success" && token.isNotEmpty()
        val data = j.optJSONObject("data")
        val uid = when {
            j.has("user_id") -> j.opt("user_id").toString()
            data != null && data.has("user_id") -> data.opt("user_id").toString()
            data != null && data.has("id") -> data.opt("id").toString()
            else -> ""
        }.let { if (it == "null") "" else it }
        return LoginResult(ok, if (token.isEmpty()) null else token, j.optString("message", ""), uid)
    }

    fun profile(token: String?): JSONObject {
        val r = Mt.call("/api/users/profile", auth(token))
        return parse(r.body)
    }

    // ---- content: search / novel / reader / speed read ----

    /** Returns the raw data array of novels for a query (fields: id, title, image_url, etc.). */
    fun searchNovels(token: String?, word: String, page: Int = 0): JSONArray {
        val r = Mt.call(
            "/api/v2/mangatoon-api/search/list",
            auth(token) + mapOf("word" to word, "type" to "0", "page" to page.toString())
        )
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    /** One reader page. GET /api/fictions/content; the response counts as a read server side. */
    fun fictionsContent(token: String?, episodeId: String): JSONObject {
        val r = Mt.call("/api/fictions/content", auth(token) + mapOf("id" to episodeId, "prefetch" to "1"))
        return parse(r.body)
    }

    /** Encrypted mark-as-read so a page counts toward reading rewards. */
    fun trackRead(token: String?, contentId: String, episodeId: String, readToken: String?): Boolean {
        val inner = HashMap<String, String>()
        inner["content_id"] = contentId
        inner["episode_id"] = episodeId
        if (!readToken.isNullOrEmpty()) inner["read_token"] = readToken
        val r = Mt.callEncrypted("/api/track/read", inner, token)
        return parse(r.body).optString("status") == "success"
    }

    fun like(token: String?, contentId: String, episodeId: String): JSONObject {
        val r = Mt.call("/api/content/like", auth(token), "content_id=${enc(contentId)}&episode_id=${enc(episodeId)}")
        return parse(r.body)
    }

    fun follow(token: String?, userId: String): JSONObject {
        val r = Mt.call("/api/relationship/follow", auth(token), "user_id=${enc(userId)}&source=mobi")
        return parse(r.body)
    }

    fun report(token: String?, contentId: String): JSONObject {
        val r = Mt.call("/api/content/reportContentTitle", auth(token), "content_id=${enc(contentId)}&reason=")
        return parse(r.body)
    }

    fun comments(token: String?, contentId: String, episodeId: String, page: Int = 0): JSONArray {
        val extra = auth(token) + mapOf("content_id" to contentId, "limit" to "20", "page" to page.toString()) +
            (if (episodeId.isNotEmpty()) mapOf("episode_id" to episodeId) else emptyMap())
        val r = Mt.call("/api/comments/index", extra)
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    fun postComment(token: String?, contentId: String, episodeId: String, content: String): JSONObject {
        val r = Mt.call(
            "/api/comments/create",
            auth(token),
            "content_id=${enc(contentId)}&episode_id=${enc(episodeId)}&content=${enc(content)}"
        )
        return parse(r.body)
    }

    fun groupChatList(token: String?): JSONObject {
        val r = Mt.call("/api/feeds/getGroupChatList", auth(token))
        return parse(r.body)
    }

    fun syncMessages(token: String?, conversationId: String, minId: Long): JSONArray {
        val body = "conversation_id=${enc(conversationId)}&min_id=$minId"
        val r = Mt.call("/api/feeds/syncMessage", auth(token), body)
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    fun boxList(token: String?): JSONObject {
        val r = Mt.call("/api/treasureBox/list", auth(token))
        return parse(r.body)
    }

    fun boxDetail(token: String?, id: String, page: Int): JSONObject {
        val r = Mt.call("/api/treasureBox/detail", auth(token) + mapOf("id" to id, "page" to page.toString()))
        return parse(r.body)
    }

    fun boxOpen(token: String?, id: String, conversationId: String): JSONObject {
        val body = "id=${enc(id)}&conversation_id=${enc(conversationId)}"
        val r = Mt.call("/api/treasureBox/open", auth(token), body)
        return parse(r.body)
    }

    fun boxTrigger(token: String?, conversationId: String): JSONObject {
        val body = if (conversationId.isEmpty()) "" else "conversation_id=${enc(conversationId)}"
        val r = Mt.call("/api/treasureBox/trigger", auth(token), body)
        return parse(r.body)
    }

    fun receiveRewards(token: String?): JSONObject {
        val r = Mt.call("/api/treasureBox/receiveRewards", auth(token), "")
        return parse(r.body)
    }
}
