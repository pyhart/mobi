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

    // ---- discovery: users, groups, members, profiles, relationships ----

    /** Search creators/users by name. Returns the raw data array (user_id/id, nickname, image_url). */
    fun searchUsers(token: String?, word: String, page: Int = 0): JSONArray {
        val r = Mt.call("/api/v2/mangatoon-api/search/authors", auth(token) + mapOf("word" to word, "page" to page.toString()))
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    /** The ranked list of all public group chats. Each row: index, group_id, name, chat_user_count, is_full, is_joined. */
    fun groupRank(token: String?): JSONArray {
        val r = Mt.call("/api/groupChat/groupChatRank", auth(token))
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    fun joinGroup(token: String?, conversationId: String): Boolean {
        val body = "conversation_id=${enc(conversationId)}&remarks="
        return sendOk(Mt.call("/api/feeds/join", auth(token), body))
    }

    /** Members of a group conversation; pass a non-empty word to search within it. */
    fun participants(token: String?, conversationId: String, page: Int = 0, word: String = ""): JSONArray {
        val base = auth(token) + mapOf("conversation_id" to conversationId, "page" to page.toString())
        val path = if (word.isNotEmpty()) "/api/feeds/searchParticipants" else "/api/feeds/getParticipants"
        val extra = if (word.isNotEmpty()) base + mapOf("word" to word, "limit" to "100") else base
        return parse(Mt.call(path, extra).body).optJSONArray("data") ?: JSONArray()
    }

    /** Group/conversation profile: name, image, description, member count.
     *  Verified live: this endpoint takes `id` (the conversation id), NOT `conversation_id`
     *  (passing `conversation_id` returns "params error"). */
    fun conversationInfo(token: String?, conversationId: String): JSONObject {
        val r = Mt.call("/api/feeds/getConversationInfo", auth(token) + mapOf("id" to conversationId))
        val j = parse(r.body)
        return j.optJSONObject("data") ?: j
    }

    /** Recently-read history for the home screen (server side). Rows carry content_id,
     *  last_read_episode_title, read_episode_count, total_episode_count, read_percentage. */
    fun readHistory(token: String?, page: Int = 0): JSONArray {
        val r = Mt.call("/api/v2/mangatoon-api/contentReadHistory/getHistories", auth(token) + mapOf("page" to page.toString()))
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    fun userInfo(token: String?, userId: String): JSONObject {
        val r = Mt.call("/api/users/info", auth(token) + mapOf("user_id" to userId))
        val j = parse(r.body)
        return j.optJSONObject("data") ?: j
    }

    fun followersOf(token: String?, userId: String): JSONArray {
        val r = Mt.call("/api/relationship/followers", auth(token) + mapOf("user_id" to userId))
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    /** My own followers. Rows carry is_mutual_following and, for mutuals, a DM conversation_id
     *  (sc_*). That is the REST source for the private-chat list. */
    fun myFollowers(token: String?): JSONArray {
        val r = Mt.call("/api/relationship/followers", auth(token))
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    fun followsOf(token: String?, userId: String): JSONArray {
        val r = Mt.call("/api/relationship/follows", auth(token) + mapOf("user_id" to userId))
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    fun unfollow(token: String?, userId: String): Boolean =
        sendOk(Mt.call("/api/relationship/unFollow", auth(token), "user_id=${enc(userId)}&source=mobi"))

    fun block(token: String?, userId: String): Boolean =
        sendOk(Mt.call("/api/relationship/block", auth(token), "user_id=${enc(userId)}"))

    /** Update own profile fields (nickname, biography, gender, image_url). */
    fun updateProfile(token: String?, fields: Map<String, String>): Boolean {
        val body = fields.entries.joinToString("&") { "${it.key}=${enc(it.value)}" }
        return sendOk(Mt.call("/api/users/update", auth(token), body))
    }

    fun syncMessages(token: String?, conversationId: String, minId: Long): JSONArray {
        val body = "conversation_id=${enc(conversationId)}&min_id=$minId"
        val r = Mt.call("/api/feeds/syncMessage", auth(token), body)
        return parse(r.body).optJSONArray("data") ?: JSONArray()
    }

    // ---- chat actions: send text/reply, image, voice, mark read, delete ----

    private fun sendOk(r: com.mobi.app.net.MtResp): Boolean = parse(r.body).optString("status") == "success"

    /** Send a text message; pass a reply target to quote it (WhatsApp-style reply). */
    fun sendText(token: String?, conversationId: String, text: String, reply: com.mobi.app.data.ChatMessage? = null): Boolean {
        val sb = StringBuilder("conversation_id=${enc(conversationId)}&type=2&title=${enc(text)}")
        if (reply != null) {
            sb.append("&replied_id=${enc(reply.id.toString())}")
            sb.append("&replied_text=${enc(reply.text)}")
            sb.append("&replied_type=${enc(reply.type.toString())}")
        }
        return sendOk(Mt.call("/api/feeds/sendMessage", auth(token), sb.toString()))
    }

    /** Upload raw bytes to MangaToon's image store; returns the hosted url (used for images and voice). */
    fun uploadImage(token: String?, bytes: ByteArray, filename: String): String? {
        val boundary = "----mobi" + System.nanoTime().toString(16)
        val head = (
            "--$boundary\r\n" +
                "Content-Disposition: form-data; name=\"image\"; filename=\"$filename\"; filesize=${bytes.size}\r\n" +
                "Content-Type: application/octet-stream\r\n\r\n"
            ).toByteArray(Charsets.UTF_8)
        val tail = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
        val body = head + bytes + tail
        val r = Mt.callBytes("/api/common/uploadImage", auth(token), body, "multipart/form-data; boundary=$boundary")
        val j = parse(r.body)
        return firstUrl(j)
    }

    private fun firstUrl(j: JSONObject): String? {
        val direct = j.optString("image_url", "").ifEmpty { j.optString("url", "") }
        if (direct.isNotEmpty()) return direct
        val d = j.optJSONObject("data") ?: return null
        return d.optString("image_url", "").ifEmpty { d.optString("url", "") }.ifEmpty { null }
    }

    fun sendImage(token: String?, conversationId: String, imageUrl: String, width: Int = 0, height: Int = 0): Boolean {
        val sb = StringBuilder("conversation_id=${enc(conversationId)}&type=3&image_url=${enc(imageUrl)}")
        if (width > 0) sb.append("&image_width=$width")
        if (height > 0) sb.append("&image_height=$height")
        return sendOk(Mt.call("/api/feeds/sendMessage", auth(token), sb.toString()))
    }

    fun sendVoice(token: String?, conversationId: String, mediaUrl: String, durationSec: Int): Boolean {
        val body = "conversation_id=${enc(conversationId)}&type=5&media_url=${enc(mediaUrl)}&media_duration=$durationSec"
        return sendOk(Mt.call("/api/feeds/sendMessage", auth(token), body))
    }

    fun sendSticker(token: String?, conversationId: String, stickerUrl: String): Boolean {
        val body = "conversation_id=${enc(conversationId)}&type=4&sticker_url=${enc(stickerUrl)}"
        return sendOk(Mt.call("/api/feeds/sendMessage", auth(token), body))
    }

    /** Buy and send a group gift box. type 1 = coins split, 2 = equal; amount total, count slots. */
    fun sendBox(token: String?, conversationId: String, type: Int, amount: Int, count: Int, desc: String): JSONObject {
        val body = "type=$type&total_amount=$amount&total_count=$count&conversation_id=${enc(conversationId)}&desc=${enc(desc)}"
        return parse(Mt.call("/api/treasureBox/exchangeAndSend", auth(token), body).body)
    }

    fun markRead(token: String?, conversationId: String, messageId: Long): Boolean {
        val body = "conversation_id=${enc(conversationId)}&message_id=$messageId"
        return sendOk(Mt.call("/api/feeds/markRead", auth(token), body))
    }

    fun deleteMessage(token: String?, conversationId: String, messageId: Long): Boolean {
        val body = "conversation_id=${enc(conversationId)}&message_id=$messageId"
        return sendOk(Mt.call("/api/feeds/retractMessage", auth(token), body))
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

    // ---- daily coupon ----

    /** Daily coupon status: whether today's coupon is claimable and how many days are checked in. */
    fun dailyCoupon(token: String?): JSONObject {
        val r = Mt.call("/api/activityDailyCoupon/index", auth(token))
        val j = parse(r.body)
        return j.optJSONObject("data") ?: j
    }

    /** Claim today's daily coupon. */
    fun takeDailyCoupon(token: String?): Boolean =
        sendOk(Mt.call("/api/activityDailyCoupon/takeCoupons", auth(token), ""))

    // ---- bulk like ----

    /**
     * Like every episode of a title, walking episodes from [firstEpisodeId] using fictionsContent's
     * next-episode link, up to [max] episodes. Returns the number of successful likes.
     */
    fun likeAll(token: String?, contentId: String, firstEpisodeId: String, max: Int = 200): Int {
        var epId = firstEpisodeId
        val seen = HashSet<String>()
        var liked = 0
        var guard = 0
        while (epId.isNotEmpty() && seen.add(epId) && guard < max) {
            guard++
            val ok = like(token, contentId, epId).optString("status") == "success"
            if (ok) liked++
            val content = fictionsContent(token, epId)
            val data = content.optJSONObject("data")
            val next = data?.optJSONObject("next")?.opt("id")?.toString()
                ?: content.optJSONObject("next")?.opt("id")?.toString()
                ?: ""
            epId = if (next == "null") "" else next
        }
        return liked
    }
}
