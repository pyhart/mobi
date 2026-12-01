package com.mobi.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import com.mobi.app.ui.theme.WaGreen

@Composable
fun SettingsScreen(onBack: () -> Unit, onSignOut: () -> Unit) {
    var keepAlive by remember { mutableStateOf(true) }
    var bootStart by remember { mutableStateOf(true) }
    var notifyGrab by remember { mutableStateOf(true) }
    var notifySystem by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFF7F8FA)).verticalScroll(rememberScrollState())) {
        TopBar(title = "Settings", onBack = onBack)
        GroupLabel("Grabber")
        CardGroup {
            SwitchRow("Keep service alive", "Hold a wake lock on minimum data", keepAlive) { keepAlive = it }
            SwitchRow("Start on boot", "Resume grabbing after restart", bootStart) { bootStart = it }
        }
        GroupLabel("Notifications")
        CardGroup {
            SwitchRow("Grab alerts", "Notify when a box is claimed", notifyGrab) { notifyGrab = it }
            SwitchRow("System notices", "Likes, followers, comments", notifySystem) { notifySystem = it }
        }
        GroupLabel("Account")
        CardGroup {
            TextRow("Sign out", onClick = onSignOut)
        }
        GroupLabel("About")
        CardGroup {
            TextRow("Version 0.1.0") {}
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    Surface(color = Color.White, shadowElevation = 1.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = WaDeep,
                modifier = Modifier.size(26.dp).clickable { onBack() }
            )
            Spacer(Modifier.width(10.dp))
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = InkPrimary)
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text.uppercase(),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = InkSecondary,
        modifier = Modifier.padding(start = 24.dp, top = 18.dp, bottom = 6.dp)
    )
}

@Composable
private fun CardGroup(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Column { content() }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, color = InkPrimary)
            Text(subtitle, fontSize = 13.sp, color = InkSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = WaGreen)
        )
    }
}

@Composable
private fun TextRow(title: String, onClick: () -> Unit) {
    Text(
        title,
        fontSize = 16.sp,
        color = InkPrimary,
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(horizontal = 16.dp, vertical = 14.dp)
    )
}
