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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import kotlinx.coroutines.withContext

private data class ProfileData(val name: String, val email: String, val coins: Int, val points: Int)

@Composable
fun ProfileScreen(onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val profile by produceState<ProfileData?>(initialValue = null) {
        value = withContext(Dispatchers.IO) {
            val t = Session.token(ctx) ?: return@withContext null
            val d = MtApi.profile(t).optJSONObject("data") ?: return@withContext null
            val id = d.opt("id")?.toString() ?: ""
            if (id.isNotEmpty() && id != "null") Session.saveUid(ctx, id)
            ProfileData(
                name = d.optString("nickname", ""),
                email = d.optString("email", ""),
                coins = d.optInt("coin_balance", 0),
                points = d.optInt("points", 0)
            )
        }
    }
    val grabbed by GrabberStatus.grabbed.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFFF7F8FA)).verticalScroll(rememberScrollState())
    ) {
        ProfileHeader(
            name = profile?.name?.ifEmpty { null } ?: (Session.email(ctx) ?: "Signed in"),
            subtitle = profile?.email?.ifEmpty { null } ?: "Signed in"
        )
        Spacer(Modifier.height(12.dp))
        StatsRow(coins = profile?.coins ?: 0, points = profile?.points ?: 0, grabbed = grabbed)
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
}

@Composable
private fun ProfileHeader(name: String, subtitle: String) {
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
            Avatar(name = name, size = 72.dp)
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
