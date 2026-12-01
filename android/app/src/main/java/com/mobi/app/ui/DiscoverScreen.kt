package com.mobi.app.ui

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
    var tab by remember { mutableStateOf(0) }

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

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) { results = emptyList(); searched = false; return@LaunchedEffect }
        delay(450)
        results = withContext(Dispatchers.IO) { userCardsFrom(MtApi.searchUsers(Session.token(ctx), q)) }
        searched = true
    }

    SearchBox(query = query, hint = "Search people", onChange = { query = it })
    when {
        !searched && query.isBlank() -> Hint("Find creators and users by name.")
        searched && results.isEmpty() -> Hint("No people found.")
        else -> LazyColumn {
            items(results, key = { it.id }) { u ->
                UserRow(u) { UserNav.id = u.id; UserNav.name = u.name; onOpenUser() }
            }
        }
    }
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
                var joined by remember(g.id) { mutableStateOf(g.joined) }
                GroupRow(g, joined) {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { MtApi.joinGroup(Session.token(ctx), g.id) }
                        if (ok) { joined = true; toast("Joined ${g.name}") } else toast("Could not join")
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
private fun GroupRow(g: GroupRank, joined: Boolean, onJoin: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("${g.rank}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = InkSecondary, modifier = Modifier.width(26.dp))
        AvatarImg(name = g.name, image = g.image, size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(g.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${g.members} members", color = InkSecondary, fontSize = 13.sp)
        }
        val label = if (joined) "Joined" else if (g.full) "Full" else "Join"
        val canJoin = !joined && !g.full
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = if (canJoin) WaGreen else Color(0xFFE0E4E8),
            modifier = if (canJoin) Modifier.clickable { onJoin() } else Modifier
        ) {
            Text(label, color = if (canJoin) Color.White else InkSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
    }
}

@Composable
private fun Hint(text: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(top = 50.dp), contentAlignment = Alignment.TopCenter) {
        Text(text, color = InkSecondary, fontSize = 15.sp)
    }
}
