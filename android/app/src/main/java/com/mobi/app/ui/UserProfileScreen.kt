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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.Session
import com.mobi.app.data.UserCard
import com.mobi.app.data.UserNav
import com.mobi.app.data.UserProfileData
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import com.mobi.app.ui.theme.WaGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun UserProfileScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val token = Session.token(ctx)
    var reload by remember { mutableIntStateOf(0) }
    var tab by remember { mutableStateOf(0) }
    val userId = UserNav.id
    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show()

    val data by produceState<UserProfileData?>(initialValue = null, userId, reload) {
        value = if (userId.isEmpty()) null else withContext(Dispatchers.IO) {
            val info = MtApi.userInfo(token, userId)
            UserProfileData(
                id = userId,
                name = info.optString("nickname", "").ifEmpty { info.optString("name", "") }.ifEmpty { UserNav.name.ifEmpty { "User" } },
                image = info.optString("image_url", "").ifEmpty { null },
                bio = info.optString("biography", "").ifEmpty { info.optString("intro", "") },
                following = info.optBoolean("is_following", false),
                followers = userCardsFrom(MtApi.followersOf(token, userId)),
                follows = userCardsFrom(MtApi.followsOf(token, userId))
            )
        }
    }

    var following by remember(data) { mutableStateOf(data?.following ?: false) }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Surface(color = Color.White, shadowElevation = 1.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = WaDeep, modifier = Modifier.size(26.dp).clickable { onBack() })
                Spacer(Modifier.width(10.dp))
                Text(data?.name ?: UserNav.name.ifEmpty { "Profile" }, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary)
            }
        }

        val d = data
        if (d == null) {
            Box(modifier = Modifier.fillMaxWidth().padding(top = 50.dp), contentAlignment = Alignment.TopCenter) {
                Text("Loading profile...", color = InkSecondary)
            }
            return@Column
        }

        LazyColumn {
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    AvatarImg(name = d.name, image = d.image, size = 88.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(d.name, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = InkPrimary)
                    if (d.bio.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(d.bio, color = InkSecondary, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        Stat("${d.followers.size}", "Followers")
                        Stat("${d.follows.size}", "Following")
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (following) Color(0xFFE0E4E8) else WaGreen,
                            modifier = Modifier.clickable {
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) {
                                        if (following) MtApi.unfollow(token, d.id) else MtApi.follow(token, d.id).optString("status") == "success"
                                    }
                                    if (ok) { following = !following; toast(if (following) "Following" else "Unfollowed") } else toast("Could not update")
                                }
                            }
                        ) {
                            Text(if (following) "Following" else "Follow", color = if (following) InkPrimary else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 9.dp))
                        }
                        Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF0F2F5), modifier = Modifier.clickable {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { MtApi.block(token, d.id) }
                                toast(if (ok) "Blocked" else "Could not block")
                            }
                        }) {
                            Text("Block", color = Color(0xFFD9534F), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp))
                        }
                    }
                }
            }
            item {
                Row(modifier = Modifier.padding(start = 16.dp, bottom = 6.dp)) {
                    listOf("Followers", "Following").forEachIndexed { i, label ->
                        val active = i == tab
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = 22.dp).clickable { tab = i }) {
                            Text(label, color = if (active) WaDeep else InkSecondary, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, fontSize = 15.sp, modifier = Modifier.padding(vertical = 6.dp))
                            Box(modifier = Modifier.height(2.dp).width(if (active) 24.dp else 0.dp).background(WaDeep))
                        }
                    }
                }
            }
            val rows = if (tab == 0) d.followers else d.follows
            if (rows.isEmpty()) {
                item { Text(if (tab == 0) "No followers yet" else "Not following anyone", color = InkSecondary, fontSize = 14.sp, modifier = Modifier.padding(16.dp)) }
            } else {
                items(rows, key = { it.id }) { u ->
                    ProfileUserRow(u) { UserNav.id = u.id; UserNav.name = u.name; reload++ }
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = InkPrimary)
        Text(label, fontSize = 13.sp, color = InkSecondary)
    }
}

@Composable
private fun ProfileUserRow(u: UserCard, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 16.dp, vertical = 9.dp)) {
        AvatarImg(name = u.name, image = u.image, size = 42.dp)
        Spacer(Modifier.width(12.dp))
        Text(u.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
