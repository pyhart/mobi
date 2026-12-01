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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.NovelNav
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SpeedReadScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val novel = NovelNav.selected

    var target by remember { mutableStateOf("100") }
    var samePage by remember { mutableStateOf((novel?.episodes ?: 0) <= 1) }
    var markRead by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    var failed by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf("") }

    fun stop() { running = false }

    fun start() {
        val total = target.toIntOrNull()?.coerceIn(1, 100000) ?: 100
        val startEp: String = novel?.firstEpisodeId?.takeIf { it.isNotEmpty() }
            ?: run { result = "This title has no readable episode."; return }
        running = true; done = 0; failed = 0; result = ""
        val token = Session.token(ctx)
        val t0 = System.currentTimeMillis()
        scope.launch {
            var ep = startEp
            var p = 0
            while (running && p < total) {
                val j = withContext(Dispatchers.IO) { MtApi.fictionsContent(token, ep) }
                if (j.optString("status") != "success") { failed++; break }
                val contentId = (j.opt("content_id") ?: "").toString()
                val curEp = (j.opt("episode_id") ?: ep).toString()
                val readToken = j.optString("read_token", "").ifEmpty { null }
                if (markRead && contentId.isNotEmpty()) {
                    withContext(Dispatchers.IO) { MtApi.trackRead(token, contentId, curEp, readToken) }
                }
                p++; done = p
                if (!samePage) {
                    val nextId = j.optJSONObject("next")?.let { (it.opt("id"))?.toString() }
                    if (nextId.isNullOrEmpty()) break
                    ep = nextId
                    delay(250)
                }
            }
            val secs = (System.currentTimeMillis() - t0) / 1000.0
            result = "Sent $done reads in ${"%.1f".format(secs)}s" + if (failed > 0) " ($failed failed)" else ""
            running = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Surface(color = Color.White, shadowElevation = 1.dp) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = WaDeep,
                    modifier = Modifier.size(26.dp).clickable { stop(); onBack() }
                )
                Spacer(Modifier.width(10.dp))
                Text("Speed read", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary)
            }
        }

        Column(modifier = Modifier.padding(20.dp)) {
            Text(novel?.title ?: "", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
            Spacer(Modifier.height(16.dp))

            Text("Pages to read", fontSize = 13.sp, color = InkSecondary)
            Spacer(Modifier.height(6.dp))
            Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF0F2F5), modifier = Modifier.width(120.dp)) {
                BasicTextField(
                    value = target,
                    onValueChange = { if (!running) target = it.filter(Char::isDigit).take(6) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = TextStyle(color = InkPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
            Spacer(Modifier.height(14.dp))

            Toggle("Cycle the same page", samePage, enabled = !running) { samePage = it }
            Spacer(Modifier.height(8.dp))
            Toggle("Mark each page as read", markRead, enabled = !running) { markRead = it }
            Spacer(Modifier.height(20.dp))

            if (running || done > 0) {
                Text("$done read" + (if (failed > 0) " · $failed failed" else ""), fontSize = 15.sp, color = InkPrimary, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
            }
            if (result.isNotEmpty()) {
                Text(result, fontSize = 14.sp, color = InkSecondary)
                Spacer(Modifier.height(14.dp))
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (running) Color(0xFFD9534F) else WaDeep,
                modifier = Modifier.fillMaxWidth().clickable { if (running) stop() else start() }
            ) {
                Text(
                    if (running) "Stop" else "Start",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().then(if (enabled) Modifier.clickable { onChange(!on) } else Modifier)
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .background(if (on) WaDeep else Color(0xFFDADEE3), RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (on) Text("✓", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 15.sp, color = InkPrimary)
    }
}
