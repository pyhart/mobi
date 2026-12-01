package com.mobi.app.ui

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
import com.mobi.app.data.ChatNav
import com.mobi.app.data.Member
import com.mobi.app.data.Session
import com.mobi.app.data.UserNav
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun GroupMembersScreen(onBack: () -> Unit, onOpenUser: () -> Unit) {
    val ctx = LocalContext.current
    val convId = ChatNav.selected?.conversationId ?: ""
    var query by remember { mutableStateOf("") }
    var members by remember { mutableStateOf<List<Member>?>(null) }

    LaunchedEffect(query) {
        if (convId.isEmpty()) { members = emptyList(); return@LaunchedEffect }
        val q = query.trim()
        if (q.isNotEmpty()) delay(400)
        members = withContext(Dispatchers.IO) {
            val arr = MtApi.participants(Session.token(ctx), convId, 0, q)
            val out = ArrayList<Member>()
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                val id = (m.opt("id") ?: m.opt("user_id") ?: "").toString()
                if (id.isEmpty() || id == "null") continue
                out.add(
                    Member(
                        id = id,
                        name = m.optString("nickname", "").ifEmpty { m.optString("name", "") }.ifEmpty { "Member" },
                        image = m.optString("image_url", "").ifEmpty { null },
                        role = m.optInt("role", 0)
                    )
                )
            }
            out
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Surface(color = Color.White, shadowElevation = 1.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = WaDeep, modifier = Modifier.size(26.dp).clickable { onBack() })
                Spacer(Modifier.width(10.dp))
                Text("Members", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary)
            }
        }
        Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFF0F2F5), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).height(42.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (query.isEmpty()) Text("Search members", color = InkSecondary, fontSize = 16.sp)
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(color = InkPrimary, fontSize = 16.sp), modifier = Modifier.fillMaxWidth())
                }
            }
        }
        val list = members
        when {
            list == null -> Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) { Text("Loading members...", color = InkSecondary) }
            list.isEmpty() -> Box(modifier = Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) { Text("No members found.", color = InkSecondary) }
            else -> LazyColumn {
                items(list, key = { it.id }) { m ->
                    MemberRow(m) { UserNav.id = m.id; UserNav.name = m.name; onOpenUser() }
                }
            }
        }
    }
}

private fun roleLabel(role: Int): String = when (role) {
    2 -> "Owner"
    1 -> "Admin"
    else -> ""
}

@Composable
private fun MemberRow(m: Member, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 16.dp, vertical = 10.dp)) {
        AvatarImg(name = m.name, image = m.image, size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Text(m.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        val role = roleLabel(m.role)
        if (role.isNotEmpty()) {
            Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFEFF6F3)) {
                Text(role, color = WaDeep, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
            }
        }
    }
}
