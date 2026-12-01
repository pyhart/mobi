package com.mobi.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CardGiftcard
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import com.mobi.app.data.ChatMessage
import com.mobi.app.data.ChatNav
import com.mobi.app.data.RootDb
import com.mobi.app.data.Sample
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.mobi.app.ui.theme.BubbleIn
import com.mobi.app.ui.theme.BubbleOut
import com.mobi.app.ui.theme.ChatWallpaper
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import com.mobi.app.ui.theme.WaGreen

private val hm = SimpleDateFormat("HH:mm", Locale.US)

private fun boxIdFrom(m: JSONObject): String? {
    val raw = m.optString("extra_data", "")
    if (raw.isEmpty() || raw == "null") return null
    return try {
        val v = JSONObject(raw).opt("treasure_box_id")?.toString()
        if (v.isNullOrEmpty() || v == "0" || v == "null") null else v
    } catch (e: Exception) {
        null
    }
}

private fun restMessages(ctx: Context, convId: String): List<ChatMessage>? {
    return try {
        val token = Session.token(ctx) ?: return null
        val arr = MtApi.syncMessages(token, convId, 0L)
        val uid = Session.uid(ctx)
        val out = ArrayList<ChatMessage>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val sender = m.optString("from_user_id", m.optString("senderUid", ""))
            val created = m.optLong("created_at", m.optLong("createAt", 0L))
            val time = if (created > 0) hm.format(Date(created * 1000)) else ""
            out.add(
                ChatMessage(
                    id = m.optLong("message_id", m.optLong("id", i.toLong())),
                    fromMe = uid.isNotEmpty() && sender == uid,
                    author = sender,
                    text = m.optString("title", ""),
                    time = time,
                    boxId = boxIdFrom(m)
                )
            )
        }
        out
    } catch (e: Exception) {
        null
    }
}

@Composable
fun ChatThreadScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val sel = ChatNav.selected
    val name = (sel?.name ?: "").ifEmpty { "Chat" }
    var draft by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<ChatMessage?>(null) }

    // REST sync by default (no root prompt). Only once the grabber is enabled do we read the
    // device DB, which gives the live thread; otherwise the REST sync, then sample.
    val live by produceState<List<ChatMessage>?>(initialValue = null, sel?.conversationId) {
        val id = sel?.conversationId
        value = if (id.isNullOrEmpty()) null
        else withContext(Dispatchers.IO) {
            if (Session.grabberEnabled(ctx)) RootDb.messages(ctx, id) ?: restMessages(ctx, id)
            else restMessages(ctx, id)
        }
    }
    val messages = live ?: Sample.thread(name)

    Column(modifier = Modifier.fillMaxSize().background(ChatWallpaper)) {
        ThreadTopBar(name = name, onBack = onBack)
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp)
        ) {
            items(messages, key = { it.id }) { m ->
                SwipeToReply(onReply = { replyTo = m }) { Bubble(m) }
            }
        }
        if (replyTo != null) {
            ReplyBanner(replyTo!!, onCancel = { replyTo = null })
        }
        InputBar(draft = draft, onChange = { draft = it }, onSend = {
            draft = ""
            replyTo = null
        })
    }
}

// Swipe a bubble to the right to set it as the reply target, WhatsApp style.
@Composable
private fun SwipeToReply(onReply: () -> Unit, content: @Composable () -> Unit) {
    var offsetPx by remember { mutableStateOf(0f) }
    val maxDrag = 140f
    val threshold = 56f
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (offsetPx > threshold) onReply()
                        offsetPx = 0f
                    },
                    onDragCancel = { offsetPx = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        offsetPx = (offsetPx + dragAmount).coerceIn(0f, maxDrag)
                    }
                )
            }
            .offset { IntOffset(offsetPx.roundToInt(), 0) }
    ) { content() }
}

@Composable
private fun ReplyBanner(m: ChatMessage, onCancel: () -> Unit) {
    Surface(color = Color(0xFFF0F2F5)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Box(modifier = Modifier.width(3.dp).height(34.dp).background(WaDeep))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (m.fromMe) "You" else (m.author.ifEmpty { "Reply" }),
                    color = WaDeep,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Text(
                    m.text.ifEmpty { if (m.boxId != null) "Gift box" else "" },
                    color = InkSecondary,
                    fontSize = 13.sp,
                    maxLines = 1
                )
            }
            Text(
                "✕",
                color = InkSecondary,
                fontSize = 16.sp,
                modifier = Modifier.clickable { onCancel() }.padding(start = 10.dp)
            )
        }
    }
}

@Composable
private fun ThreadTopBar(name: String, onBack: () -> Unit) {
    Surface(color = Color.White, shadowElevation = 1.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = WaDeep,
                modifier = Modifier.size(26.dp).clickable { onBack() }
            )
            Spacer(Modifier.width(8.dp))
            Avatar(name = name, size = 38.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary)
                Text("online", fontSize = 12.sp, color = InkSecondary)
            }
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage) {
    val align = if (m.fromMe) Alignment.End else Alignment.Start
    val color = if (m.fromMe) BubbleOut else BubbleIn
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalAlignment = align
    ) {
        Surface(
            color = color,
            shape = RoundedCornerShape(14.dp),
            shadowElevation = 1.dp,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (m.boxId != null) {
                    GiftBubble(boxId = m.boxId)
                    Spacer(Modifier.height(6.dp))
                }
                Text(m.text, color = InkPrimary, fontSize = 15.sp)
                Spacer(Modifier.height(2.dp))
                Text(m.time, color = InkSecondary, fontSize = 11.sp, modifier = Modifier.align(Alignment.End))
            }
        }
    }
}

@Composable
private fun GiftBubble(boxId: String) {
    Surface(
        color = Color(0xFFFFF3E0),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(10.dp)
        ) {
            Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = Color(0xFFFF7D54), modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Treasure box", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = InkPrimary)
                Text("Box $boxId", fontSize = 12.sp, color = InkSecondary)
            }
            Surface(color = WaGreen, shape = RoundedCornerShape(20.dp)) {
                Text(
                    "Claim",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun InputBar(draft: String, onChange: (String) -> Unit, onSend: () -> Unit) {
    Surface(color = Color.White, shadowElevation = 2.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(8.dp)
        ) {
            Surface(
                color = Color(0xFFF0F2F5),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    if (draft.isEmpty()) {
                        Text("Message", color = InkSecondary, fontSize = 16.sp)
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = onChange,
                        textStyle = TextStyle(color = InkPrimary, fontSize = 16.sp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(WaGreen)
                    .clickable { if (draft.isNotBlank()) onSend() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
    }
}
