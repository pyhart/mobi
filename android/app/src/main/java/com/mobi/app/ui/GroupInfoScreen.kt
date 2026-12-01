package com.mobi.app.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.ChatNav
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class GroupInfo(val name: String, val image: String?, val desc: String, val members: Int)

@Composable
fun GroupInfoScreen(onBack: () -> Unit, onOpenMembers: () -> Unit) {
    val ctx = LocalContext.current
    val sel = ChatNav.selected
    val convId = sel?.conversationId ?: ""

    val info by produceState<GroupInfo?>(initialValue = null, convId) {
        value = if (convId.isEmpty()) null else withContext(Dispatchers.IO) {
            val j = MtApi.conversationInfo(Session.token(ctx), convId)
            GroupInfo(
                name = j.optString("name", "").ifEmpty { sel?.name ?: "Group" },
                image = j.optString("image_url", "").ifEmpty { sel?.image },
                desc = j.optString("description", "").ifEmpty { j.optString("intro", "") },
                members = j.optInt("chat_user_count", j.optInt("member_count", 0))
            )
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Surface(color = Color.White, shadowElevation = 1.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = WaDeep, modifier = Modifier.size(26.dp).clickable { onBack() })
                Spacer(Modifier.width(10.dp))
                Text("Group info", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary)
            }
        }

        val d = info
        Column(modifier = Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AvatarImg(name = d?.name ?: sel?.name ?: "Group", image = d?.image ?: sel?.image, size = 96.dp)
            Spacer(Modifier.height(12.dp))
            Text(d?.name ?: sel?.name ?: "Group", fontWeight = FontWeight.Bold, fontSize = 22.sp, color = InkPrimary, textAlign = TextAlign.Center)
            if (d != null && d.members > 0) {
                Spacer(Modifier.height(4.dp))
                Text("${d.members} members", fontSize = 14.sp, color = InkSecondary)
            }
            if (d != null && d.desc.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(d.desc, fontSize = 14.sp, color = InkSecondary, textAlign = TextAlign.Center)
            }
            if (d == null) {
                Spacer(Modifier.height(14.dp))
                Text("Loading...", fontSize = 14.sp, color = InkSecondary)
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFF0F2F5),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clickable { onOpenMembers() }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                Icon(Icons.Filled.Group, contentDescription = null, tint = WaDeep, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text("View members", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkPrimary, modifier = Modifier.weight(1f))
                Text("›", fontSize = 22.sp, color = InkSecondary)
            }
        }
    }
}
