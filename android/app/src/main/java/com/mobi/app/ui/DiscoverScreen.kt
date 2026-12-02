package com.mobi.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.GroupRank
import com.mobi.app.data.GroupState
import com.mobi.app.data.Session
import com.mobi.app.data.UserCard
import com.mobi.app.data.UserNav
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import com.mobi.app.ui.theme.WaGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

// Group membership as shown on the Join button. groupChatRank gives JOINED vs not; REQUESTED is
// our own locally tracked state for approval-pending groups (see GroupState).
private enum class Member { JOINED, REQUESTED, JOIN, FULL }

internal fun userCardsFrom(arr: JSONArray): List<UserCard> {
    val out = ArrayList<UserCard>()
    for (i in 0 until arr.length()) {
        val u = arr.optJSONObject(i) ?: continue
        val id = (u.opt("user_id") ?: u.opt("id") ?: "").toString()
        if (id.isEmpty() || id == "null") continue
        val name = u.optString("nickname", "").ifEmpty { u.optString("name", "") }.ifEmpty { "User" }
        val img = u.optString("image_url", "").ifEmpty { null }
        val sub = u.optString("description", "").ifEmpty { u.optString("intro", "") }
        out.add(UserCard(id, name, img, sub))
    }
    return out
}

@Composable
fun DiscoverScreen(onBack: () -> Unit, onOpenUser: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = WaDeep,
                modifier = Modifier.size(26.dp).clickable { onBack() }
            )
            Spacer(Modifier.width(10.dp))
            Text("Discover", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = InkPrimary)
        }
        Row(modifier = Modifier.padding(horizontal = 16.dp)) {
            listOf("People", "Groups").forEachIndexed { i, label ->
                val active = i == tab
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(end = 22.dp).clickable { tab = i }
                ) {
                    Text(label, color = if (active) WaDeep else InkSecondary, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, fontSize = 15.sp, modifier = Modifier.padding(vertical = 6.dp))
                    Box(modifier = Modifier.height(2.dp).width(if (active) 24.dp else 0.dp).background(WaDeep))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        if (tab == 0) PeopleTab(onOpenUser) else GroupsTab()
    }
}

@Composable
private fun PeopleTab(onOpenUser: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<UserCard>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    // Default list (blank query): everyone across the groups the user is in. There is no global
    // "all users" endpoint, so the people you can discover are the members of your common groups.
    var people by remember { mutableStateOf<List<UserCard>?>(null) }

    LaunchedEffect(Unit) {
        people = withContext(Dispatchers.IO) { commonGroupPeople(ctx) }
    }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) { results = emptyList(); searched = false; return@LaunchedEffect }
        delay(450)
        results = withContext(Dispatchers.IO) { userCardsFrom(MtApi.searchUsers(Session.token(ctx), q)) }
        searched = true
    }

    val open: (UserCard) -> Unit = { u -> UserNav.id = u.id; UserNav.name = u.name; onOpenUser() }
    SearchBox(query = query, hint = "Search people", onChange = { query = it })
    when {
        query.isNotBlank() -> when {
            !searched -> Hint("Searching...")
            results.isEmpty() -> Hint("No people found.")
            else -> LazyColumn { items(results, key = { it.id }) { u -> UserRow(u) { open(u) } } }
        }
        people == null -> Hint("Loading people from your groups...")
        people!!.isEmpty() -> Hint("Join a group to discover people, or search by name.")
        else -> LazyColumn { items(people!!, key = { it.id }) { u -> UserRow(u) { open(u) } } }
    }
}

// Members across the groups the user has joined, deduped, excluding the user themselves. Capped
// so a user in dozens of groups does not fan out into dozens of member calls on open.
private fun commonGroupPeople(ctx: Context): List<UserCard> {
    val token = Session.token(ctx)
    val myId = Session.uid(ctx)
    val rank = MtApi.groupRank(token)
    val joined = ArrayList<String>()
    for (i in 0 until rank.length()) {
        val g = rank.optJSONObject(i) ?: continue
        if (!g.optBoolean("is_joined", false)) continue
        val id = (g.opt("group_id") ?: g.opt("conversation_id") ?: "").toString()
        if (id.isNotEmpty() && id != "null") joined.add(id)
    }
    val seen = LinkedHashMap<String, UserCard>()
    for (gid in joined.take(8)) {
        for (u in userCardsFrom(MtApi.participants(token, gid, 0))) {
            if (u.id != myId) seen.putIfAbsent(u.id, u)
        }
        if (seen.size >= 200) break
    }
    return seen.values.toList()
}

@Composable
private fun GroupsTab() {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<GroupRank>?>(null) }
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()

    LaunchedEffect(Unit) {
        groups = withContext(Dispatchers.IO) {
            val arr = MtApi.groupRank(Session.token(ctx))
            val out = ArrayList<GroupRank>()
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val id = (g.opt("group_id") ?: g.opt("conversation_id") ?: "").toString()
                if (id.isEmpty() || id == "null") continue
                out.add(
                    GroupRank(
                        rank = g.optInt("index", i + 1),
                        id = id,
                        name = g.optString("name", "Group"),
                        image = g.optString("image_url", "").ifEmpty { null },
                        members = g.optInt("chat_user_count", 0),
                        full = g.optBoolean("is_full", false),
                        joined = g.optBoolean("is_joined", false)
                    )
                )
            }
            out
        }
    }

    val list = groups
    when {
        list == null -> Hint("Loading groups...")
        list.isEmpty() -> Hint("No groups to show.")
        else -> LazyColumn {
            items(list, key = { it.id }) { g ->
                var state by remember(g.id) {
                    mutableStateOf(
                        when {
                            g.joined -> Member.JOINED
                            g.full -> Member.FULL
                            GroupState.isRequested(ctx, g.id) -> Member.REQUESTED
                            else -> Member.JOIN
                        }
                    )
                }
                GroupRow(g, state) {
                    state = Member.REQUESTED // immediate feedback; corrected below once confirmed
                    scope.launch {
                        val token = Session.token(ctx)
                        val ok = withContext(Dispatchers.IO) { MtApi.joinGroup(token, g.id) }
                        if (!ok) { state = Member.JOIN; toast("Could not join"); return@launch }
                        // Open groups join right away; approval groups stay pending. is_join on the
                        // conversation is the authoritative "am I a member now" answer.
                        val member = withContext(Dispatchers.IO) {
                            MtApi.conversationInfo(token, g.id).optBoolean("is_join", false)
                        }
                        if (member) {
                            GroupState.clearRequested(ctx, g.id); state = Member.JOINED; toast("Joined")
                        } else {
                            GroupState.addRequested(ctx, g.id); state = Member.REQUESTED; toast("Request sent")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchBox(query: String, hint: String, onChange: (String) -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFF0F2F5), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(42.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.fillMaxWidth()) {
                if (query.isEmpty()) Text(hint, color = InkSecondary, fontSize = 16.sp)
                BasicTextField(query, onChange, singleLine = true, textStyle = TextStyle(color = InkPrimary, fontSize = 16.sp), modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun UserRow(u: UserCard, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 16.dp, vertical = 10.dp)) {
        AvatarImg(name = u.name, image = u.image, size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(u.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (u.subtitle.isNotEmpty()) Text(u.subtitle, color = InkSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun GroupRow(g: GroupRank, state: Member, onJoin: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("${g.rank}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkSecondary, modifier = Modifier.width(26.dp))
        AvatarImg(name = g.name, image = g.image, size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(g.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${g.members} members", color = InkSecondary, fontSize = 13.sp)
        }
        val label = when (state) {
            Member.JOINED -> "Joined"
            Member.REQUESTED -> "Requested"
            Member.FULL -> "Full"
            Member.JOIN -> "Join"
        }
        // Only "Join" is actionable; members and pending requests show a flat, non-tappable chip.
        val actionable = state == Member.JOIN
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (actionable) WaGreen else Color(0xFFE0E4E8),
            modifier = if (actionable) Modifier.clickable { onJoin() } else Modifier
        ) {
            Text(label, color = if (actionable) Color.White else InkSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun Hint(text: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(top = 50.dp), contentAlignment = Alignment.TopCenter) {
        Text(text, color = InkSecondary, fontSize = 15.sp)
    }
}
