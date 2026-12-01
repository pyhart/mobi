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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobi.app.data.ComicCard
import com.mobi.app.data.Sample
import com.mobi.app.ui.theme.InkPrimary
import com.mobi.app.ui.theme.InkSecondary
import com.mobi.app.ui.theme.Mango

@Composable
fun HomeScreen(onSearch: () -> Unit = {}) {
    LazyColumn(modifier = Modifier.fillMaxSize().background(Color.White)) {
        item { HomeTopBar(onSearch) }
        item { FeaturedBanner() }
        item { SectionHeader("Continue reading") }
        item {
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(Sample.continueReading, key = { it.id }) { WideCard(it) }
            }
        }
        item { SectionHeader("For you") }
        items(Sample.forYou.chunked(3)) { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                row.forEach { card ->
                    Box(modifier = Modifier.weight(1f)) { GridCard(card) }
                }
                repeat(3 - row.size) { Box(modifier = Modifier.weight(1f)) {} }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HomeTopBar(onSearch: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text("mobi", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Mango)
        Spacer(Modifier.weight(1f))
        Icon(
            Icons.Filled.Search,
            contentDescription = "Search",
            tint = InkPrimary,
            modifier = Modifier.size(24.dp).clickable { onSearch() }
        )
    }
}

@Composable
private fun FeaturedBanner() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(160.dp)
    ) {
        Box(
            modifier = Modifier.background(
                Brush.horizontalGradient(listOf(Color(0xFFFF7D54), Color(0xFFFFB199)))
            )
        ) {
            Column(modifier = Modifier.align(Alignment.BottomStart).padding(18.dp)) {
                Text("Featured today", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text("Pick up where you left off", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        color = InkPrimary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 10.dp)
    )
}

@Composable
private fun WideCard(card: ComicCard) {
    Column(modifier = Modifier.width(140.dp)) {
        Box(
            modifier = Modifier
                .width(140.dp)
                .height(90.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(card.tint))
        )
        Spacer(Modifier.height(6.dp))
        Text(card.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = InkPrimary, maxLines = 1)
        Text(card.subtitle, color = InkSecondary, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun GridCard(card: ComicCard) {
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(card.tint))
        )
        Spacer(Modifier.height(6.dp))
        Text(card.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = InkPrimary, maxLines = 1)
        Text(card.subtitle, color = InkSecondary, fontSize = 12.sp, maxLines = 1)
    }
}
