package com.mobi.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.CommentItem
import com.mobi.app.data.Library
import com.mobi.app.data.Novel
import com.mobi.app.data.NovelNav
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.Mango
import com.mobi.app.ui.theme.WaDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun NovelScreen(onBack: () -> Unit, onRead: () -> Unit, onSpeed: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val novel = NovelNav.selected
    if (novel == null) {
        Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
            Text("No novel selected", color = InkSecondary)
        }
        return
    }
    var saved by remember { mutableStateOf(Library.isSaved(ctx, novel.id)) }
    var liked by remember { mutableStateOf(Library.isLiked(ctx, novel.id)) }
    var comments by remember { mutableStateOf<List<CommentItem>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show()

    // Remember as recently read + load comments.
    androidx.compose.runtime.LaunchedEffect(novel.id) {
        Library.rememberRead(ctx, novel)
        comments = withContext(Dispatchers.IO) { loadComments(ctx, novel) }
    }

    LazyColumn(modifier = Modifier.fillMaxWidth().background(Color.White)) {
        item {
            Box {
                NovelCover(novel.cover, novel.title, modifier = Modifier.fillMaxWidth().height(220.dp))
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.padding(12.dp).size(28.dp).clickable { onBack() }
                )
            }
        }
        item {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(novel.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                if (novel.author.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("by ${novel.author}", fontSize = 14.sp, color = InkSecondary)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("${novel.episodes} pages")
                    Chip("${novel.watch} reads")
                    if (novel.isEnd) Chip("completed")
                }
                Spacer(Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Read", Icons.Filled.MenuBook, modifier = Modifier.weight(1f)) { onRead() }
                    PrimaryButton("Speed read", Icons.Filled.Speed, modifier = Modifier.weight(1f)) { onSpeed() }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionButton(if (saved) "Saved" else "Save", if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder) {
                        saved = Library.toggleSave(ctx, novel)
                        toast(if (saved) "Saved to library" else "Removed")
                    }
                    ActionButton(if (liked) "Liked" else "Like", Icons.Filled.Favorite) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                MtApi.like(Session.token(ctx), novel.id, novel.firstEpisodeId ?: "").optString("status") == "success"
                            }
                            if (ok) { Library.addLiked(ctx, novel); liked = true }
                            toast(if (ok) "Liked" else "Could not like")
                        }
                    }
                    if (novel.authorId != null) {
                        ActionButton("Follow", Icons.Filled.PersonAdd) {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) {
                                    MtApi.follow(Session.token(ctx), novel.authorId).optString("status") == "success"
                                }
                                toast(if (ok) "Following" else "Could not follow")
                            }
                        }
                    }
                    ActionButton("Like all", Icons.Filled.DoneAll) {
                        val first = novel.firstEpisodeId ?: ""
                        if (first.isEmpty()) { toast("No episodes to like"); return@ActionButton }
                        toast("Liking every chapter...")
                        scope.launch {
                            val n = withContext(Dispatchers.IO) { MtApi.likeAll(Session.token(ctx), novel.id, first) }
                            toast(if (n > 0) "Liked $n chapters" else "Could not like")
                        }
                    }
                    ActionButton("Report", Icons.Filled.Flag) {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                MtApi.report(Session.token(ctx), novel.id).optString("status") == "success"
                            }
                            toast(if (ok) "Reported" else "Could not report")
                        }
                    }
                }

                if (novel.description.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text(novel.description, fontSize = 14.sp, color = InkSecondary)
                }
                Spacer(Modifier.height(18.dp))
                Text("Comments", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                Spacer(Modifier.height(8.dp))
                CommentComposer(draft, onChange = { draft = it }) {
                    val text = draft.trim()
                    if (text.isEmpty()) return@CommentComposer
                    draft = ""
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            MtApi.postComment(Session.token(ctx), novel.id, novel.firstEpisodeId ?: "", text).optString("status") == "success"
                        }
                        toast(if (ok) "Posted" else "Could not post")
                        if (ok) comments = withContext(Dispatchers.IO) { loadComments(ctx, novel) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (comments.isEmpty()) {
            item { Text("No comments yet.", color = InkSecondary, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        } else {
            items(comments, key = { it.id }) { c -> CommentRow(c) }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

private fun loadComments(ctx: android.content.Context, novel: Novel): List<CommentItem> {
    val arr = MtApi.comments(Session.token(ctx), novel.id, novel.firstEpisodeId ?: "")
    val out = ArrayList<CommentItem>()
    for (i in 0 until arr.length()) {
        val c = arr.optJSONObject(i) ?: continue
        val u = c.optJSONObject("user")
        out.add(
            CommentItem(
                id = (c.opt("id") ?: i).toString(),
                user = u?.optString("nickname")?.ifEmpty { u.optString("name") } ?: "someone",
                userId = u?.let { (it.opt("id"))?.toString() },
                content = c.optString("content", ""),
                likes = c.optInt("like_count", c.optInt("support_count", 0))
            )
        )
    }
    return out
}

@Composable
private fun Chip(text: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFF0F2F5)) {
        Text(text, fontSize = 12.sp, color = InkSecondary, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
private fun PrimaryButton(text: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(12.dp), color = WaDeep, modifier = modifier.clickable { onClick() }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun ActionButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF0F2F5), modifier = Modifier.clickable { onClick() }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Mango, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text(text, color = InkPrimary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CommentComposer(draft: String, onChange: (String) -> Unit, onSend: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFF0F2F5), modifier = Modifier.weight(1f)) {
            Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (draft.isEmpty()) Text("Add a comment", color = InkSecondary, fontSize = 14.sp)
                BasicTextField(
                    value = draft,
                    onValueChange = onChange,
                    textStyle = TextStyle(color = InkPrimary, fontSize = 14.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(shape = RoundedCornerShape(20.dp), color = WaDeep, modifier = Modifier.clickable { onSend() }) {
            Text("Post", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
        }
    }
}

@Composable
private fun CommentRow(c: CommentItem) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(c.user, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = InkPrimary)
        Spacer(Modifier.height(2.dp))
        Text(c.content, fontSize = 14.sp, color = InkSecondary)
        Spacer(Modifier.height(2.dp))
        Text("${c.likes} likes", fontSize = 11.sp, color = InkSecondary)
    }
}
