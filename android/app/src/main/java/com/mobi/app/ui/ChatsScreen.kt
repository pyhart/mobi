package com.mobi.app.ui

import android.content.Context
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.mobi.app.data.ChatSummary
import com.mobi.app.data.Sample
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.mobi.app.ui.theme.Divider
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.UnreadBadge
import com.mobi.app.ui.theme.WaDeep

private fun loadGroups(ctx: Context): List<ChatSummary>? {
    return try {
        val token = Session.token(ctx) ?: return null
        val j = MtApi.groupChatList(token)
        val data = j.optJSONArray("data") ?: return null
        val out = ArrayList<ChatSummary>()
        for (i in 0 until data.length()) {
            val sec = data.optJSONObject(i) ?: continue
            val list = sec.optJSONArray("list") ?: continue
            for (k in 0 until list.length()) {
                val g = list.optJSONObject(k) ?: continue
                val id = g.opt("conversation_id")?.toString() ?: continue
                out.add(ChatSummary(id, g.optString("name", ""), "", "", 0, true))
            }
        }
        out
    } catch (e: Exception) {
        null
    }
}

@Composable
fun ChatsScreen(onOpenChat: (String) -> Unit) {
    val ctx = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    val live by produceState<List<ChatSummary>?>(initialValue = null) {
        value = if (Session.loggedIn(ctx)) withContext(Dispatchers.IO) { loadGroups(ctx) } else null
    }
    val messages = live ?: Sample.chats

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Text(
            text = "Chats",
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            color = InkPrimary,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp)
        )
        SearchField(query = query, onChange = { query = it })
        Spacer(Modifier.height(10.dp))
        Segmented(selected = tab, onSelect = { tab = it })
        Spacer(Modifier.height(4.dp))

        if (tab == 0) {
            val rows = messages.filter {
                query.isBlank() || it.name.contains(query, true) || it.lastText.contains(query, true)
            }
            LazyColumn {
                items(rows, key = { it.conversationId }) { c ->
                    ChatRow(
                        name = c.name,
                        last = c.lastText,
                        time = c.time,
                        unread = c.unread,
                        onClick = { onOpenChat(c.name) }
                    )
                }
            }
        } else {
            LazyColumn {
                items(Sample.alerts, key = { it.id }) { a ->
                    AlertRow(title = a.title, text = a.text, time = a.time)
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFF0F2F5),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(40.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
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
    val labels = listOf("Messages", "Notifications")
    Row(modifier = Modifier.padding(horizontal = 16.dp)) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(end = 20.dp)
                    .clickable { onSelect(i) }
            ) {
                Text(
                    text = label,
                    color = if (active) WaDeep else InkSecondary,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                Box(
                    modifier = Modifier
                        .height(2.dp)
                        .width(if (active) 24.dp else 0.dp)
                        .background(WaDeep)
                )
            }
        }
    }
}

@Composable
private fun ChatRow(name: String, last: String, time: String, unread: Int, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Avatar(name = name, size = 50.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(last, color = InkSecondary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(time, color = if (unread > 0) WaDeep else InkSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            if (unread > 0) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(UnreadBadge),
                    contentAlignment = Alignment.Center
                ) {
                    Text(unread.toString(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Spacer(Modifier.size(20.dp))
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 78.dp)
            .height(1.dp)
            .background(Divider)
    )
}

@Composable
private fun AlertRow(title: String, text: String, time: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = InkPrimary)
            Spacer(Modifier.height(2.dp))
            Text(text, color = InkSecondary, fontSize = 14.sp)
        }
        Text(time, color = InkSecondary, fontSize = 12.sp)
    }
    Box(modifier = Modifier.fillMaxWidth().padding(start = 16.dp).height(1.dp).background(Divider))
}
