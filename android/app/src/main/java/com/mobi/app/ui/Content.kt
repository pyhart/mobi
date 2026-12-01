package com.mobi.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.mobi.app.data.Novel
import com.mobi.app.ui.theme.InkPrimary
import org.json.JSONObject

/** Parse one novel from a MangaToon search/detail JSON row. */
internal fun novelFromJson(o: JSONObject): Novel {
    val feRaw = o.opt("first_episode")
    val fe = when (feRaw) {
        is JSONObject -> (feRaw.opt("id") ?: feRaw.opt("episode_id"))?.toString()
        null -> null
        else -> feRaw.toString()
    }
    val authorObj = o.optJSONObject("author")
    val authorName = authorObj?.optString("name") ?: o.optString("author", "")
    val authorId = authorObj?.let { (it.opt("id") ?: it.opt("user_id"))?.toString() }
    val cover = o.optString("image_url", "").ifEmpty { o.optString("big_image_url", "") }
    return Novel(
        id = (o.opt("id") ?: "").toString(),
        title = o.optString("title", ""),
        cover = cover.ifEmpty { null },
        episodes = o.optInt("open_episodes_count", 0),
        watch = o.optLong("watch_count", 0),
        isEnd = o.optBoolean("is_end", false) || o.optInt("is_end", 0) == 1,
        author = authorName ?: "",
        authorId = authorId?.ifEmpty { null },
        firstEpisodeId = fe?.ifEmpty { null },
        description = o.optString("description", "")
    )
}

/** Cover art with a colored, titled placeholder when there is no image. */
@Composable
internal fun NovelCover(cover: String?, title: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.background(Color(0xFFE9ECF1)), contentAlignment = Alignment.Center) {
        if (!cover.isNullOrEmpty()) {
            AsyncImage(
                model = cover,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                title.take(18),
                color = InkPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(8.dp)
            )
        }
    }
}
