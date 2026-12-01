package com.mobi.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Redeem
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.Session
import com.mobi.app.grab.GrabberStatus
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.Mango
import com.mobi.app.ui.theme.WaDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ProfileData(
    val name: String,
    val email: String,
    val coins: Int,
    val points: Int,
    val image: String?,
    val bio: String
)

@Composable
fun ProfileScreen(onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var reload by remember { mutableIntStateOf(0) }

    val profile by produceState<ProfileData?>(initialValue = null, reload) {
        value = withContext(Dispatchers.IO) {
            val t = Session.token(ctx) ?: return@withContext null
            val d = MtApi.profile(t).optJSONObject("data") ?: return@withContext null
            val id = d.opt("id")?.toString() ?: ""
            if (id.isNotEmpty() && id != "null") Session.saveUid(ctx, id)
            ProfileData(
                name = d.optString("nickname", ""),
                email = d.optString("email", ""),
                coins = d.optInt("coin_balance", 0),
                points = d.optInt("points", 0),
                image = d.optString("image_url", "").ifEmpty { null },
                bio = d.optString("biography", "").ifEmpty { d.optString("introduction", "") }
            )
        }
    }
    val grabbed by GrabberStatus.grabbed.collectAsState()

    var editing by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                toast = "Updating avatar..."
                val ok = withContext(Dispatchers.IO) {
                    val t = Session.token(ctx) ?: return@withContext false
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext false
                    val url = MtApi.uploadImage(t, bytes, "avatar.jpg") ?: return@withContext false
                    MtApi.updateProfile(t, mapOf("image_url" to url))
                }
                toast = if (ok) "Avatar updated" else "Avatar update failed"
                if (ok) reload++
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFFF7F8FA)).verticalScroll(rememberScrollState())
    ) {
        ProfileHeader(
            name = profile?.name?.ifEmpty { null } ?: (Session.email(ctx) ?: "Signed in"),
            subtitle = profile?.email?.ifEmpty { null } ?: "Signed in",
            image = profile?.image,
            onPickAvatar = { avatarPicker.launch("image/*") }
        )
        Spacer(Modifier.height(12.dp))
        StatsRow(coins = profile?.coins ?: 0, points = profile?.points ?: 0, grabbed = grabbed)
        Spacer(Modifier.height(12.dp))
        MenuGroup(
            listOf(
                Triple(Icons.Filled.Edit, "Edit profile") { editing = true },
                Triple(Icons.Filled.Redeem, "Daily coupon") {
                    scope.launch {
                        toast = "Claiming daily coupon..."
                        val ok = withContext(Dispatchers.IO) { MtApi.takeDailyCoupon(Session.token(ctx)) }
                        toast = if (ok) "Daily coupon claimed" else "Already claimed today"
                    }
                }
            )
        )
        Spacer(Modifier.height(12.dp))
        MenuGroup(
            listOf(
                Triple(Icons.Filled.Bookmark, "Library") {},
                Triple(Icons.Filled.History, "Reading history") {},
                Triple(Icons.Filled.CardGiftcard, "Treasure records") {}
            )
        )
        Spacer(Modifier.height(12.dp))
        MenuGroup(
            listOf(
                Triple(Icons.Filled.Settings, "Settings", onOpenSettings)
            )
        )
        Spacer(Modifier.height(24.dp))
    }

    if (editing) {
        EditProfileDialog(
            currentName = profile?.name ?: "",
            currentBio = profile?.bio ?: "",
            onDismiss = { editing = false },
            onSave = { name, bio ->
                editing = false
                scope.launch {
                    toast = "Saving..."
                    val ok = withContext(Dispatchers.IO) {
                        val fields = HashMap<String, String>()
                        if (name.isNotBlank()) fields["nickname"] = name.trim()
                        fields["biography"] = bio.trim()
                        MtApi.updateProfile(Session.token(ctx), fields)
                    }
                    toast = if (ok) "Profile saved" else "Save failed"
                    if (ok) reload++
                }
            }
        )
    }

    val msg = toast
    if (msg != null) {
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(2000)
            toast = null
        }
        Box(modifier = Modifier.fillMaxSize().padding(bottom = 40.dp), contentAlignment = Alignment.BottomCenter) {
            Surface(shape = RoundedCornerShape(20.dp), color = Color(0xCC000000)) {
                Text(msg, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
            }
        }
    }
}

@Composable
private fun EditProfileDialog(
    currentName: String,
    currentBio: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(currentName) }
    var bio by remember { mutableStateOf(currentBio) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit profile") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nickname") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it },
                    label = { Text("Bio") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, bio) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ProfileHeader(name: String, subtitle: String, image: String?, onPickAvatar: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .background(Brush.verticalGradient(listOf(Mango, Color(0xFFFFB199))))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(contentAlignment = Alignment.BottomEnd, modifier = Modifier.clickable { onPickAvatar() }) {
                AvatarImg(name = name, image = image, size = 72.dp)
                Surface(shape = CircleShape, color = Color.White, shadowElevation = 2.dp) {
                    Icon(
                        Icons.Filled.Edit,
                        contentDescription = "Change avatar",
                        tint = WaDeep,
                        modifier = Modifier.size(22.dp).padding(4.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
        }
    }
}

@Composable
private fun StatsRow(coins: Int, points: Int, grabbed: Int) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("Coins", coins.toString())
            Stat("Points", points.toString())
            Stat("Grabbed", grabbed.toString())
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = WaDeep)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 13.sp, color = InkSecondary)
    }
}

@Composable
private fun MenuGroup(items: List<Triple<ImageVector, String, () -> Unit>>) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Column {
            items.forEach { (icon, label, action) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { action() }.padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = WaDeep, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(label, fontSize = 16.sp, color = InkPrimary, modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null, tint = InkSecondary)
                }
            }
        }
    }
}
