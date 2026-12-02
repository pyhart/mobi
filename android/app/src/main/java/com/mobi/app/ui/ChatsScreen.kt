package com.mobi.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.ChatNav
import com.mobi.app.data.ChatSummary
import com.mobi.app.data.RootDb
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.Divider
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.UnreadBadge
import com.mobi.app.ui.theme.WaDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private sealed interface ChatLoad {
    object Loading : ChatLoad
    object NeedSignIn : ChatLoad
    data class Data(val list: List<ChatSummary>) : ChatLoad
}

private fun firstNonEmpty(o: JSONObject, vararg keys: String): String {
    for (key in keys) {
        val v = o.optString(key, "")
        if (v.isNotEmpty() && v != "null") return v
    }
    return ""
}

private fun relTime(sec: Long): String {
    if (sec <= 0) return ""
    val diff = System.currentTimeMillis() / 1000 - sec
    return when {
        diff < 60 -> "now"
        diff < 3600 -> "${diff / 60}m"
        diff < 86400 -> "${diff / 3600}h"
        diff < 604800 -> "${diff / 86400}d"
        else -> "${diff / 604800}w"
    }
}

// getGroupChatList is the only conversation list MangaToon exposes over REST. Its payload has
// been seen as both nested sections (data[].list[]) and a flat array of conversations, so we
// handle either. Each row is a group (id like gc_*, type 6) or a one-to-one chat (type 5).
// There is no REST source for system notices, so the Notifications tab stays empty here.
private fun restGroups(ctx: Context): List<ChatSummary>? {
    return try {
        val token = Session.token(ctx) ?: return null
        val j = MtApi.groupChatList(token)
        // status != success means the token is missing/expired ("Please login first"); signal that
        // (return null) rather than pretending there are no chats.
        if (j.optString("status") != "success") return null
        val data = j.optJSONArray("data") ?: org.json.JSONArray()
        val rows = ArrayList<org.json.JSONObject>()
        for (i in 0 until data.length()) {
            val el = data.optJSONObject(i) ?: continue
            val list = el.optJSONArray("list")
            if (list != null) {
                for (k in 0 until list.length()) list.optJSONObject(k)?.let { rows.add(it) }
            } else {
                rows.add(el) // flat shape: the element is the conversation itself
            }
        }
        val out = ArrayList<Pair<Long, ChatSummary>>()
        for (g in rows) {
            val id = (g.opt("conversation_id") ?: g.opt("id"))?.toString() ?: continue
            if (id.isEmpty() || id == "null") continue
            // Prefer explicit type; otherwise infer from the id prefix (groups are gc_*).
            val type = g.optInt("type", -1)
            val isGroup = if (type >= 0) type == 6 else id.startsWith("gc_")
            val lm = g.optJSONObject("last_message")
            val last = if (lm != null) firstNonEmpty(lm, "title", "text", "content")
            else firstNonEmpty(g, "last_message", "description", "content", "subtitle", "summary")
            val unread = g.optInt("unread_count", g.optInt("unread", 0))
            val ts = lm?.optLong("created_at", 0L)?.takeIf { it > 0 }
                ?: g.optLong("updated_at", g.optLong("last_message_at", g.optLong("updated_time", 0L)))
            val image = firstNonEmpty(g, "image_url", "icon", "avatar").ifEmpty { null }
            out.add(ts to ChatSummary(id, g.optString("name", ""), last, relTime(ts), unread, isGroup, if (isGroup) "group" else "dm", image))
        }
        // Newest conversation first, so a chat with a fresh message rises to the top.
        out.sortByDescending { it.first }
        out.map { it.second }
    } catch (e: Exception) {
        null
    }
}

// getGroupChatList returns only groups, so the private list comes from mutual followers: every
// follower whose is_mutual_following is true carries a DM conversation_id (sc_*). This is the
// REST source for private chats; it has no unread count or last-message preview (only the
// device DB does), so those stay zero/blank until the thread is opened.
private fun restDms(ctx: Context): List<ChatSummary> {
    return try {
        val token = Session.token(ctx) ?: return emptyList()
        val arr = MtApi.myFollowers(token)
        val out = ArrayList<ChatSummary>()
        for (i in 0 until arr.length()) {
            val u = arr.optJSONObject(i) ?: continue
            if (!u.optBoolean("is_mutual_following", false)) continue
            val conv = firstNonEmpty(u, "conversation_id")
            if (conv.isEmpty()) continue
            out.add(
                ChatSummary(
                    conversationId = conv,
                    name = firstNonEmpty(u, "nickname", "name", "username"),
                    lastText = "",
                    time = "",
                    unread = 0,
                    isGroup = false,
                    kind = "dm",
                    image = firstNonEmpty(u, "image_url", "avatar", "icon").ifEmpty { null }
                )
            )
        }
        out
    } catch (e: Exception) {
        emptyList()
    }
}

@Composable
fun ChatsScreen(onOpenChat: () -> Unit, onDiscover: () -> Unit = {}) {
    val ctx = LocalContext.current
    // rememberSaveable so the chosen segment survives opening a chat and pressing back: without
    // it the screen recomposes fresh on return and snaps back to Private, which looked like back
    // "redirecting to the private chat".
    var tab by rememberSaveable { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }

    // Poll every 10s so a chat with a new message rises to the top and unread counts update
    // until the user opens the thread (opening marks it read, which the next poll reflects).
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            // 45s, not 10s: each tick hits getGroupChatList + followers, and MangaToon rate-limits
            // the IP ("excessive request frequency, access restricted") when clients poll too hard.
            delay(45000)
            tick++
        }
    }

    // Root (the on-device DB) is opt-in via the grabber. Until it is turned on the app never spawns
    // su, so the chat list loads over REST with no superuser prompt: getGroupChatList for groups
    // plus mutual followers for private chats. The device DB only adds unread counts, last-message
    // previews and the complete private list (including non-mutual conversations) once enabled.
    val load by produceState<ChatLoad>(ChatLoad.Loading, tick) {
        value = withContext(Dispatchers.IO) {
            val fromDb = if (Session.grabberEnabled(ctx)) RootDb.conversations(ctx) else null
            if (!fromDb.isNullOrEmpty()) return@withContext ChatLoad.Data(fromDb)
            val g = restGroups(ctx)
            when {
                g != null -> ChatLoad.Data(g + restDms(ctx))
                // Not logged in: ask the user to sign in.
                Session.token(ctx).isNullOrEmpty() -> ChatLoad.NeedSignIn
                // Logged in but the list call failed (server lag right after login): stay on the
                // loading state and let the 10s poll retry, rather than flashing a scary error.
                else -> ChatLoad.Loading
            }
        }
    }
    val all = (load as? ChatLoad.Data)?.list
    val groups = all?.filter { it.kind == "group" } ?: emptyList()
    val privates = all?.filter { it.kind == "dm" } ?: emptyList()
    val notices = all?.filter { it.kind == "system" } ?: emptyList()
    // Private is always the first tab and we never auto-jump away from it: the user asked for
    // private chats to lead, even when the list is still filling in.

    fun matches(c: ChatSummary) =
        query.isBlank() || c.name.contains(query, true) || c.lastText.contains(query, true)

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
        ) {
            Text(text = "Chats", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
            Spacer(Modifier.weight(1f))
            Icon(
                Icons.Filled.Explore,
                contentDescription = "Discover people and groups",
                tint = WaDeep,
                modifier = Modifier.size(26.dp).clickable { onDiscover() }
            )
        }
        SearchField(query = query, onChange = { query = it })
        Spacer(Modifier.height(10.dp))
        Segmented(selected = tab, onSelect = { tab = it })
        Spacer(Modifier.height(4.dp))

        if (all == null) {
            EmptyHint(
                if (load is ChatLoad.Loading) "Loading chats..."
                else "Could not load your chats. Your session may have expired, sign in again from Profile."
            )
        } else when (tab) {
            2 -> {
                val rows = notices.filter { matches(it) }
                if (rows.isEmpty()) {
                    EmptyHint("No notifications yet")
                } else {
                    LazyColumn {
                        items(rows, key = { it.conversationId }) { n ->
                            AlertRow(title = n.name, text = n.lastText, time = n.time)
                        }
                    }
                }
            }
            else -> {
                val rows = (if (tab == 0) privates else groups).filter { matches(it) }
                if (rows.isEmpty()) {
                    EmptyHint(if (tab == 0) "No private chats yet" else "No group chats")
                } else {
                    LazyColumn {
                        items(rows, key = { it.conversationId }) { c ->
                            ChatRow(c = c, onClick = {
                                ChatNav.selected = c
                                onOpenChat()
                            })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) {
        Text(text, color = InkSecondary, fontSize = 15.sp)
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFF0F2F5),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(40.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.fillMaxWidth()) {
                if (query.isEmpty()) {
                    Text("Search", color = InkSecondary, fontSize = 16.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = TextStyle(color = InkPrimary, fontSize = 16.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun Segmented(selected: Int, onSelect: (Int) -> Unit) {
    val labels = listOf("Private", "Groups", "Notifications")
    Row(modifier = Modifier.padding(horizontal = 16.dp)) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(end = 20.dp).clickable { onSelect(i) }
            ) {
                Text(
                    text = label,
                    color = if (active) WaDeep else InkSecondary,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                Box(modifier = Modifier.height(2.dp).width(if (active) 24.dp else 0.dp).background(WaDeep))
            }
        }
    }
}

@Composable
private fun ChatRow(c: ChatSummary, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        AvatarImg(name = c.name, image = c.image, size = 50.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(c.name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(c.lastText, color = InkSecondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(c.time, color = if (c.unread > 0) WaDeep else InkSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            if (c.unread > 0) {
                Box(
                    modifier = Modifier.size(20.dp).clip(CircleShape).background(UnreadBadge),
                    contentAlignment = Alignment.Center
                ) {
                    Text(c.unread.toString(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Spacer(Modifier.size(20.dp))
            }
        }
    }
    Box(modifier = Modifier.fillMaxWidth().padding(start = 78.dp).height(1.dp).background(Divider))
}

@Composable
private fun AlertRow(title: String, text: String, time: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(text, color = InkSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(time, color = InkSecondary, fontSize = 12.sp)
    }
    Box(modifier = Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(Divider))
}
