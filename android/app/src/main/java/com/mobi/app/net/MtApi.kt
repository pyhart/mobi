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
