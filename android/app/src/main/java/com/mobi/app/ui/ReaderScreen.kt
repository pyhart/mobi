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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.NovelNav
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun ReaderScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val novel = NovelNav.selected
    var epId by remember { mutableStateOf(novel?.firstEpisodeId ?: "") }
    val stack = remember { mutableStateListOf<String>() }
    var data by remember { mutableStateOf<JSONObject?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(epId) {
        if (epId.isEmpty()) { loading = false; return@LaunchedEffect }
        loading = true
        data = withContext(Dispatchers.IO) { MtApi.fictionsContent(Session.token(ctx), epId) }
        loading = false
    }

    val j = data
    val ok = j?.optString("status") == "success"
    val epTitle = j?.optString("content_title") ?: (novel?.title ?: "Episode")
    val nextId = j?.optJSONObject("next")?.let { (it.opt("id"))?.toString() }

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
                    modifier = Modifier.size(26.dp).clickable { onBack() }
                )
                Spacer(Modifier.width(10.dp))
                Text(novel?.title ?: "Reader", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = InkPrimary)
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.TopCenter) {
            when {
                loading -> Text("Loading page...", color = InkSecondary)
                !ok -> Text("Could not load this page.", color = InkSecondary)
                else -> Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFF7F8FA), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(epTitle, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = InkPrimary)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "This page loaded and counts as a read. mobi does not reproduce MangaToon's " +
                                "licensed artwork or text. Open it on MangaToon to read the page itself.",
                            fontSize = 13.sp,
                            color = InkSecondary
                        )
                    }
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) {
            NavBtn("Previous", enabled = stack.isNotEmpty(), modifier = Modifier.weight(1f)) {
                if (stack.isNotEmpty()) { epId = stack.removeAt(stack.lastIndex) }
            }
            NavBtn("Next", enabled = nextId != null, modifier = Modifier.weight(1f)) {
                if (nextId != null) { stack.add(epId); epId = nextId }
            }
        }
    }
}

@Composable
private fun NavBtn(text: String, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (enabled) WaDeep else Color(0xFFDADEE3),
        modifier = modifier.then(if (enabled) Modifier.clickable { onClick() } else Modifier)
    ) {
        Text(
            text,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}
