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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.Library
import com.mobi.app.data.Novel
import com.mobi.app.data.NovelNav
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.Mango

// Home = search on top, then Recent (recently opened), Liked, Subscribed (saved).
// Recent/Liked/Subscribed are the on-device library stores, which is how MangaToon itself
// keeps favorites (there is no server "my list" endpoint). They fill in as you read, like and save.
@Composable
fun HomeScreen(onSearch: () -> Unit = {}, onOpenNovel: () -> Unit = {}) {
    val ctx = LocalContext.current
    val recent = Library.recent(ctx)
    val liked = Library.liked(ctx)
    val subscribed = Library.saved(ctx)

    val open: (Novel) -> Unit = { n -> NovelNav.selected = n; onOpenNovel() }

    LazyColumn(modifier = Modifier.fillMaxSize().background(Color.White)) {
        item { HomeTopBar() }
        item { SearchBar(onSearch) }
        item { Section("Recent", recent, "Titles you open show up here", open) }
        item { Section("Liked", liked, "Tap Like on a title to add it", open) }
        item { Section("Subscribed", subscribed, "Save a title to subscribe", open) }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HomeTopBar() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
    ) {
        Text("mobi", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Mango)
    }
}

@Composable
private fun SearchBar(onSearch: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFF0F2F5),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(42.dp).clickable { onSearch() }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp)) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Search novels", color = InkSecondary, fontSize = 16.sp)
        }
    }
}

@Composable
private fun Section(title: String, items: List<Novel>, emptyHint: String, onOpen: (Novel) -> Unit) {
    Text(
        text = title,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        color = InkPrimary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 10.dp)
    )
    if (items.isEmpty()) {
        Text(emptyHint, color = InkSecondary, fontSize = 14.sp, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
    } else {
        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(items, key = { it.id }) { n -> NovelMiniCard(n, onOpen) }
        }
    }
}

@Composable
private fun NovelMiniCard(n: Novel, onOpen: (Novel) -> Unit) {
    Column(modifier = Modifier.width(120.dp).clickable { onOpen(n) }) {
        NovelCover(
            n.cover,
            n.title,
            modifier = Modifier.width(120.dp).height(160.dp).clip(RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.height(6.dp))
        Text(n.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = InkPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (n.author.isNotEmpty()) {
            Text(n.author, color = InkSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
