package com.mobi.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.Novel
import com.mobi.app.data.NovelNav
import com.mobi.app.data.Session
import com.mobi.app.net.MtApi
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.WaDeep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun SearchScreen(onBack: () -> Unit, onOpenNovel: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Novel>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }

    // Debounced search as the user types.
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList(); searched = false; loading = false
            return@LaunchedEffect
        }
        loading = true
        delay(450)
        val found = withContext(Dispatchers.IO) {
            val arr = MtApi.searchNovels(Session.token(ctx), q)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::novelFromJson) }
                .filter { it.id.isNotEmpty() }
        }
        results = found; loading = false; searched = true
    }

    Column(modifier = Modifier.fillMaxSize().background(Color.White)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = WaDeep,
                modifier = Modifier.size(26.dp).clickable { onBack() }
            )
            Spacer(Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFFF0F2F5), modifier = Modifier.weight(1f).height(42.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) Text("Search novels", color = InkSecondary, fontSize = 16.sp)
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = InkPrimary, fontSize = 16.sp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        when {
            loading && results.isEmpty() -> Hint("Searching...")
            searched && results.isEmpty() -> Hint("No results.")
            !searched -> Hint("Search a novel to get started.")
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(results, key = { it.id }) { n ->
                        NovelTile(n, onClick = {
                            NovelNav.selected = n
                            onOpenNovel()
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelTile(n: Novel, onClick: () -> Unit) {
    Column(modifier = Modifier.clickable { onClick() }) {
        NovelCover(
            cover = n.cover,
            title = n.title,
            modifier = Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.height(6.dp))
        Text(n.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${n.watch} reads" + if (n.isEnd) " · done" else "",
            color = InkSecondary,
            fontSize = 11.sp,
            maxLines = 1
        )
    }
}

@Composable
private fun Hint(text: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) {
        Text(text, color = InkSecondary, fontSize = 15.sp)
    }
}
