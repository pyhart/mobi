package com.mobi.app.ui

import android.content.Intent
import android.os.Build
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.Session
import com.mobi.app.grab.GrabberService
import com.mobi.app.grab.GrabberStatus
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.Mango
import com.mobi.app.ui.theme.WaDeep
import com.mobi.app.ui.theme.WaGreen

@Composable
fun GrabberScreen() {
    val ctx = LocalContext.current
    val enabled by GrabberStatus.running.collectAsState()
    val grabbed by GrabberStatus.grabbed.collectAsState()
    val watching by GrabberStatus.watching.collectAsState()
    val groups by GrabberStatus.groups.collectAsState()
    val log by GrabberStatus.log.collectAsState()
    var strategy by remember { mutableStateOf(Session.strategy(ctx)) }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFFF7F8FA)).verticalScroll(rememberScrollState())
    ) {
        Text(
            "Grabber",
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            color = InkPrimary,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp)
        )

        StatusCard(
            enabled = enabled,
            onToggle = { on ->
                val intent = Intent(ctx, GrabberService::class.java).apply {
                    action = if (on) GrabberService.ACTION_START else GrabberService.ACTION_STOP
                    putExtra(GrabberService.EXTRA_STRATEGY, strategy)
                }
                if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(intent)
                } else {
                    ctx.startService(intent)
                }
            }
        )

        StrategyCard(
            strategy = strategy,
            onSelect = {
                strategy = it
                Session.saveStrategy(ctx, it)
            }
        )

        StatsCard(grabbed = grabbed, watching = watching, groups = groups)

        Text(
            "Recent activity",
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = InkPrimary,
            modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
        )
        if (log.isEmpty()) {
            Text(
                "No activity yet",
                fontSize = 14.sp,
                color = InkSecondary,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp)
            )
        } else {
            log.forEach { entry -> LogRow(entry.at, entry.result, entry.detail) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatusCard(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Box(
            modifier = Modifier.background(
                Brush.horizontalGradient(
                    if (enabled) listOf(WaDeep, WaGreen) else listOf(Color(0xFF9AA5AD), Color(0xFFB8C1C8))
                )
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(20.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (enabled) "Running" else "Stopped", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (enabled) "Watching groups for treasure boxes" else "Turn on to start auto grabbing",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 14.sp
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0x55FFFFFF),
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = Color(0x33FFFFFF)
                    )
                )
            }
        }
    }
}

@Composable
private fun StrategyCard(strategy: String, onSelect: (String) -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Strategy", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = InkPrimary)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StrategyChip("Instant", strategy == "instant") { onSelect("instant") }
                StrategyChip("Last slot", strategy == "last") { onSelect("last") }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (strategy == "instant") "Claim the moment a box is seen" else "Wait and claim the final slot",
                fontSize = 13.sp,
                color = InkSecondary
            )
        }
    }
}

@Composable
private fun StrategyChip(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (active) WaGreen else Color(0xFFF0F2F5),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            label,
            color = if (active) Color.White else InkSecondary,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun StatsCard(grabbed: Int, watching: Int, groups: Int) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Metric("Grabbed", grabbed.toString())
            Metric("Watching", watching.toString())
            Metric("Groups", groups.toString())
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Mango)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 13.sp, color = InkSecondary)
    }
}

@Composable
private fun LogRow(at: String, result: String, detail: String) {
    val color = when (result) {
        "grabbed" -> WaGreen
        "missed" -> Color(0xFFE0A000)
        else -> InkSecondary
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(36.dp)
                    .background(color, RoundedCornerShape(3.dp))
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(result.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = color)
                Text(detail, fontSize = 13.sp, color = InkSecondary)
            }
            Text(at, fontSize = 12.sp, color = InkSecondary)
        }
    }
}
