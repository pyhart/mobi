package com.mobi.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val avatarTints = listOf(
    Color(0xFFFF7D54), Color(0xFF6C8CFF), Color(0xFF53C7A0),
    Color(0xFFB39DFF), Color(0xFFFFB199), Color(0xFF7FD1C1),
    Color(0xFFF59BC0), Color(0xFFFFC978)
)

fun tintFor(key: String): Color {
    var h = 0
    for (c in key) h = h * 31 + c.code
    val idx = ((h % avatarTints.size) + avatarTints.size) % avatarTints.size
    return avatarTints[idx]
}

private fun initials(name: String): String {
    val parts = name.trim().split(" ").filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(1).uppercase()
        else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
    }
}

@Composable
fun Avatar(name: String, size: Dp = 50.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(tintFor(name)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials(name),
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = (size.value / 2.4f).sp
        )
    }
}

/** Avatar that shows the user's photo when there is one, falling back to tinted initials. */
@Composable
fun AvatarImg(name: String, image: String?, size: Dp = 50.dp) {
    if (image.isNullOrEmpty()) {
        Avatar(name = name, size = size)
    } else {
        coil.compose.AsyncImage(
            model = image,
            contentDescription = name,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape).background(tintFor(name))
        )
    }
}
