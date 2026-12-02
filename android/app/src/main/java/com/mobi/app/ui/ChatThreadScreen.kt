package com.mobi.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.mobi.app.data.ChatMessage
import com.mobi.app.data.ChatNav
import com.mobi.app.data.RootDb
import com.mobi.app.data.Session
import com.mobi.app.media.VoicePlayer
import com.mobi.app.media.VoiceRecorder
import com.mobi.app.net.MtApi
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
            // syncMessage ignores conversation_id and returns the SAME global ~500-message window
            // for every request (verified against the live API: a DM and a group both returned the
            // identical feed). Keep only this conversation's messages, or every thread shows the
            // same mix of other chats' messages.
            if (m.optString("conversation_id", "") != convId) continue
            val sender = m.optString("from_user_id", m.optString("senderUid", ""))
            val created = m.optLong("created_at", m.optLong("createAt", 0L))
            val time = if (created > 0) hm.format(Date(created * 1000)) else ""
            val type = m.optInt("type", 2)
            val img = m.optString("image_url", "").ifEmpty { m.optString("sticker_url", "") }.ifEmpty { null }
            val media = m.optString("media_url", "").ifEmpty { null }
            out.add(
                ChatMessage(
                    id = m.optLong("message_id", m.optLong("id", i.toLong())),
                    fromMe = uid.isNotEmpty() && sender == uid,
                    author = sender,
                    text = m.optString("title", ""),
                    time = time,
                    boxId = boxIdFrom(m),
                    type = type,
                    imageUrl = img,
                    audioUrl = media,
                    audioDuration = m.optInt("media_duration", 0)
                )
            )
        }
        out
    } catch (e: Exception) {
        null
    }
}

// Root (the device DB, full per-conversation history) is used only when the grabber is on; that is
// the one path that spawns su. Otherwise the thread loads over REST with no superuser prompt. REST
// only exposes the global sync window, so a quiet conversation may show few or no past messages
// until the grabber is enabled.
private fun loadThread(ctx: Context, id: String): List<ChatMessage>? =
    if (Session.grabberEnabled(ctx)) RootDb.messages(ctx, id) ?: restMessages(ctx, id)
    else restMessages(ctx, id)

@Composable
fun ChatThreadScreen(onBack: () -> Unit, onOpenMembers: () -> Unit = {}, onOpenInfo: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sel = ChatNav.selected
    val convId = sel?.conversationId
    val name = (sel?.name ?: "").ifEmpty { "Chat" }
    val isGroup = sel?.kind == "group" || sel?.isGroup == true
    var draft by remember { mutableStateOf("") }
    var replyTo by remember { mutableStateOf<ChatMessage?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var showBoxDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ChatMessage?>(null) }
    // Messages just sent, shown immediately so the bubble appears the instant you hit send. The
    // reload that follows reads from the stale sync window, which will not contain them yet, so
    // without this they would vanish from the UI. They are dropped once the real copy shows up.
    var optimistic by remember(convId) { mutableStateOf<List<ChatMessage>>(emptyList()) }
    val listState = rememberLazyListState()
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()
    val token = Session.token(ctx)

    val live by produceState<List<ChatMessage>?>(initialValue = null, convId, reload) {
        value = if (convId.isNullOrEmpty()) null
        else withContext(Dispatchers.IO) {
            val msgs = loadThread(ctx, convId)
            if (!token.isNullOrEmpty() && !msgs.isNullOrEmpty()) {
                try { MtApi.markRead(token, convId, msgs.maxOf { it.id }) } catch (e: Exception) {}
            }
            msgs
        }
    }
    val base = live ?: emptyList()
    // Drop any optimistic bubble the real thread has now caught up with (matched by my own text).
    LaunchedEffect(base) {
        if (optimistic.isNotEmpty()) {
            optimistic = optimistic.filter { o -> base.none { it.fromMe && it.text == o.text } }
        }
    }
    val messages = remember(base, optimistic) {
        (base + optimistic.filter { o -> base.none { it.fromMe && it.text == o.text } })
            .distinctBy { it.id }
    }

    // Keep the newest message in view as the thread grows or reloads.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }

    fun refreshAfter(action: suspend () -> Boolean, failMsg: String) {
        if (convId.isNullOrEmpty()) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) { action() }
            if (ok) reload++ else toast(failMsg)
        }
    }

    fun sendText() {
        val t = draft.trim()
        if (t.isEmpty() || convId.isNullOrEmpty()) return
        val r = replyTo
        draft = ""; replyTo = null
        // Show the bubble right away (negative id keeps it distinct from any real message id).
        optimistic = optimistic + ChatMessage(
            id = -System.currentTimeMillis(),
            fromMe = true,
            author = "",
            text = t,
            time = hm.format(Date()),
            boxId = null,
            type = 2
        )
        refreshAfter({ MtApi.sendText(token, convId, t, r) }, "Could not send")
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || convId.isNullOrEmpty()) return@rememberLauncherForActivityResult
        toast("Sending image...")
        refreshAfter({
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@refreshAfter false
            val url = MtApi.uploadImage(token, bytes, "image.jpg") ?: return@refreshAfter false
            MtApi.sendImage(token, convId, url)
        }, "Image send failed")
    }

    val stickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null || convId.isNullOrEmpty()) return@rememberLauncherForActivityResult
        toast("Sending sticker...")
        refreshAfter({
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@refreshAfter false
            val url = MtApi.uploadImage(token, bytes, "sticker.png") ?: return@refreshAfter false
            MtApi.sendSticker(token, convId, url)
        }, "Sticker send failed")
    }

    // --- voice note (hold to record, slide up to lock, slide left to cancel) ---
    val recorder = remember { VoiceRecorder(ctx) }
    var recording by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    val audioPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast("Microphone permission needed for voice notes")
    }
    fun hasMic() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun startRec() {
        if (!hasMic()) { audioPerm.launch(Manifest.permission.RECORD_AUDIO); return }
        if (recorder.start()) { recording = true; locked = false }
    }
    fun sendRec() {
        val secs = recorder.stop(); val file = recorder.outputFile
        recording = false; locked = false
        if (secs < 1 || file == null || convId.isNullOrEmpty()) return
        toast("Sending voice...")
        refreshAfter({
            val url = MtApi.uploadImage(token, file.readBytes(), "voice.m4a") ?: return@refreshAfter false
            MtApi.sendVoice(token, convId, url, secs)
        }, "Voice send failed")
    }
    fun cancelRec() { recorder.cancel(); recording = false; locked = false }

    Column(modifier = Modifier.fillMaxSize().background(ChatWallpaper)) {
        ThreadTopBar(name = name, image = sel?.image, isGroup = isGroup, onBack = onBack, onMembers = onOpenMembers, onInfo = onOpenInfo)
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp)
        ) {
            items(messages, key = { it.id }) { m ->
                SwipeToReply(onReply = { replyTo = m }) {
                    Bubble(
                        m = m,
                        onClaim = { boxId ->
                            if (convId != null) refreshAfter({ MtApi.boxOpen(token, boxId, convId).optString("status") == "success" }, "Could not claim")
                        },
                        onLongPress = { if (m.fromMe) pendingDelete = m }
                    )
                }
            }
        }
        if (replyTo != null) {
            ReplyBanner(replyTo!!, onCancel = { replyTo = null })
        }
        InputBar(
            draft = draft,
            onChange = { draft = it },
            onSendText = { sendText() },
            onAttachImage = { imagePicker.launch("image/*") },
            onAttachSticker = { stickerPicker.launch("image/*") },
            onGift = { showBoxDialog = true },
            recording = recording,
            locked = locked,
            onMicDown = { startRec() },
            onMicLock = { locked = true },
            onMicRelease = { sendRec() },
            onMicCancel = { cancelRec() },
            onStopSend = { sendRec() }
        )
    }

    if (showBoxDialog && convId != null) {
        SendBoxDialog(
            onDismiss = { showBoxDialog = false },
            onSend = { type, amount, count, desc ->
                showBoxDialog = false
                refreshAfter({ MtApi.sendBox(token, convId, type, amount, count, desc).optString("status") == "success" }, "Could not send box")
            }
        )
    }

    val del = pendingDelete
    if (del != null && convId != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDelete = null },
            confirmButton = {
                Text("Delete", color = Color(0xFFD9534F), fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                    pendingDelete = null
                    refreshAfter({ MtApi.deleteMessage(token, convId, del.id) }, "Could not delete")
                }.padding(8.dp))
            },
            dismissButton = {
                Text("Cancel", color = InkSecondary, modifier = Modifier.clickable { pendingDelete = null }.padding(8.dp))
            },
            title = { Text("Delete message", fontWeight = FontWeight.Bold) },
            text = { Text("Remove this message for everyone?") }
        )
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
                    m.text.ifEmpty { preview(m) },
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

private fun preview(m: ChatMessage): String = when {
    m.boxId != null || m.type == 7 -> "Gift box"
    m.type == 3 || m.type == 4 -> "Photo"
    m.type == 5 -> "Voice message"
    else -> ""
}

@Composable
private fun ThreadTopBar(name: String, image: String?, isGroup: Boolean, onBack: () -> Unit, onMembers: () -> Unit, onInfo: () -> Unit) {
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).then(if (isGroup) Modifier.clickable { onInfo() } else Modifier)
            ) {
                AvatarImg(name = name, image = image, size = 38.dp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary)
                    Text(if (isGroup) "tap for group info" else "online", fontSize = 12.sp, color = InkSecondary)
                }
            }
            if (isGroup) {
                Icon(
                    Icons.Filled.Group,
                    contentDescription = "Members",
                    tint = WaDeep,
                    modifier = Modifier.size(24.dp).clickable { onMembers() }
                )
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

@Composable
private fun Bubble(m: ChatMessage, onClaim: (String) -> Unit, onLongPress: () -> Unit) {
    val align = if (m.fromMe) Alignment.End else Alignment.Start
    val color = if (m.fromMe) BubbleOut else BubbleIn
    // Only plain text bubbles get long-press-to-delete; media bubbles keep their own taps
    // (claim, play, open) free of a competing gesture detector.
    val plain = m.boxId == null && m.imageUrl.isNullOrEmpty() && m.audioUrl.isNullOrEmpty()
    val pressMod = if (plain && m.fromMe) {
        Modifier.pointerInput(m.id) { detectTapGestures(onLongPress = { onLongPress() }) }
    } else Modifier
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
        horizontalAlignment = align
    ) {
        Surface(
            color = color,
            shape = RoundedCornerShape(14.dp),
            shadowElevation = 1.dp,
            modifier = Modifier.widthIn(max = 300.dp).then(pressMod)
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                if (m.boxId != null) {
                    GiftBubble(boxId = m.boxId, onClaim = onClaim)
                    Spacer(Modifier.height(4.dp))
                }
                if (!m.imageUrl.isNullOrEmpty()) {
                    AsyncImage(
                        model = m.imageUrl,
                        contentDescription = "Photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.widthIn(max = 240.dp).clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.height(4.dp))
                }
                if (!m.audioUrl.isNullOrEmpty()) {
                    VoiceBubble(url = m.audioUrl, seconds = m.audioDuration)
                    Spacer(Modifier.height(4.dp))
                }
                if (m.text.isNotEmpty()) {
                    Text(m.text, color = InkPrimary, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 4.dp))
                }
                Text(
                    m.time,
                    color = InkSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.End).padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun VoiceBubble(url: String, seconds: Int) {
    var playing by remember { mutableStateOf(VoicePlayer.currentUrl == url) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.widthIn(min = 150.dp).padding(4.dp).clickable {
            VoicePlayer.toggle(url) { playing = VoicePlayer.currentUrl == url }
        }
    ) {
        Box(
            modifier = Modifier.size(34.dp).clip(CircleShape).background(WaGreen),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Stop" else "Play",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.width(90.dp).height(3.dp).background(InkSecondary.copy(alpha = 0.4f), RoundedCornerShape(3.dp)))
        Spacer(Modifier.width(10.dp))
        val mm = seconds / 60
        val ss = seconds % 60
        Text("%d:%02d".format(mm, ss), color = InkSecondary, fontSize = 12.sp)
    }
}

@Composable
private fun GiftBubble(boxId: String, onClaim: (String) -> Unit) {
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
            Surface(color = WaGreen, shape = RoundedCornerShape(20.dp), modifier = Modifier.clickable { onClaim(boxId) }) {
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
private fun InputBar(
    draft: String,
    onChange: (String) -> Unit,
    onSendText: () -> Unit,
    onAttachImage: () -> Unit,
    onAttachSticker: () -> Unit,
    onGift: () -> Unit,
    recording: Boolean,
    locked: Boolean,
    onMicDown: () -> Unit,
    onMicLock: () -> Unit,
    onMicRelease: () -> Unit,
    onMicCancel: () -> Unit,
    onStopSend: () -> Unit
) {
    Surface(color = Color.White, shadowElevation = 2.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(8.dp)
        ) {
            if (recording) {
                RecordingStrip(modifier = Modifier.weight(1f), locked = locked, onCancel = onMicCancel, onSend = onStopSend)
            } else {
                Icon(
                    Icons.Filled.Image,
                    contentDescription = "Send image",
                    tint = InkSecondary,
                    modifier = Modifier.size(26.dp).clickable { onAttachImage() }
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    Icons.Filled.EmojiEmotions,
                    contentDescription = "Send sticker",
                    tint = InkSecondary,
                    modifier = Modifier.size(26.dp).clickable { onAttachSticker() }
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    Icons.Filled.CardGiftcard,
                    contentDescription = "Send gift box",
                    tint = Color(0xFFFF7D54),
                    modifier = Modifier.size(26.dp).clickable { onGift() }
                )
                Spacer(Modifier.width(8.dp))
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
            }
            Spacer(Modifier.width(8.dp))
            if (!recording && draft.isNotBlank()) {
                SendCircle(onClick = onSendText)
            } else if (!recording) {
                MicButton(onDown = onMicDown, onLock = onMicLock, onRelease = onMicRelease, onCancel = onMicCancel)
            }
        }
    }
}

@Composable
private fun SendCircle(onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).background(WaGreen).clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun MicButton(onDown: () -> Unit, onLock: () -> Unit, onRelease: () -> Unit, onCancel: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(WaGreen)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    onDown()
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        val dy = change.position.y - down.position.y
                        val dx = change.position.x - down.position.x
                        if (dy < -140f) { onLock(); break }        // slide up: hands-free lock
                        if (dx < -140f) { onCancel(); break }       // slide left: cancel
                        if (change.changedToUp()) { onRelease(); break }
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.Mic, contentDescription = "Hold to record", tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun RecordingStrip(modifier: Modifier = Modifier, locked: Boolean, onCancel: () -> Unit, onSend: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFD9534F)))
        Spacer(Modifier.width(10.dp))
        Text(
            if (locked) "Recording. Tap send when done" else "Recording. Slide up to lock, left to cancel",
            color = InkSecondary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
        if (locked) {
            Text("Cancel", color = Color(0xFFD9534F), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onCancel() }.padding(horizontal = 8.dp))
            SendCircle(onClick = onSend)
        }
    }
}

@Composable
private fun SendBoxDialog(onDismiss: () -> Unit, onSend: (Int, Int, Int, String) -> Unit) {
    var amount by remember { mutableStateOf("100") }
    var count by remember { mutableStateOf("5") }
    var desc by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Text(
                "Send",
                color = WaDeep,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    onSend(1, amount.toIntOrNull() ?: 1, count.toIntOrNull() ?: 1, desc.trim())
                }.padding(8.dp)
            )
        },
        dismissButton = {
            Text("Cancel", color = InkSecondary, modifier = Modifier.clickable { onDismiss() }.padding(8.dp))
        },
        title = { Text("Send a gift box", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                DialogField("Total coins", amount) { amount = it.filter(Char::isDigit).take(7) }
                Spacer(Modifier.height(10.dp))
                DialogField("Number of slots", count) { count = it.filter(Char::isDigit).take(4) }
                Spacer(Modifier.height(10.dp))
                DialogField("Message (optional)", desc) { desc = it.take(60) }
            }
        }
    )
}

@Composable
private fun DialogField(label: String, value: String, onChange: (String) -> Unit) {
    Column {
        Text(label, fontSize = 12.sp, color = InkSecondary)
        Spacer(Modifier.height(4.dp))
        Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFF0F2F5)) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = InkPrimary, fontSize = 15.sp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
            )
        }
    }
}
