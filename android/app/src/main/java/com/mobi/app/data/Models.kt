package com.mobi.app.data

data class ChatSummary(
    val conversationId: String,
    val name: String,
    val lastText: String,
    val time: String,
    val unread: Int,
    val isGroup: Boolean,
    val kind: String = "dm",
    val image: String? = null
)

object ChatNav {
    @Volatile var selected: ChatSummary? = null
}

data class ChatMessage(
    val id: Long,
    val fromMe: Boolean,
    val author: String,
    val text: String,
    val time: String,
    val boxId: String?,
    // MangaToon message type: 2 text, 3 image, 4 sticker, 5 voice, 7 gift box.
    val type: Int = 2,
    val imageUrl: String? = null,
    val audioUrl: String? = null,
    val audioDuration: Int = 0
)

data class AlertItem(
    val id: Long,
    val title: String,
    val text: String,
    val time: String
)

data class ComicCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val tint: Long
)

data class Novel(
    val id: String,
    val title: String,
    val cover: String?,
    val episodes: Int,
    val watch: Long,
    val isEnd: Boolean,
    val author: String,
    val authorId: String?,
    val firstEpisodeId: String?,
    val description: String
)

data class CommentItem(
    val id: String,
    val user: String,
    val userId: String?,
    val content: String,
    val likes: Int
)

/** Selected novel passed to the novel / reader / speed-read screens. */
object NovelNav {
    @Volatile var selected: Novel? = null
}

data class UserCard(
    val id: String,
    val name: String,
    val image: String?,
    val subtitle: String = ""
)

data class GroupRank(
    val rank: Int,
    val id: String,
    val name: String,
    val image: String?,
    val members: Int,
    val full: Boolean,
    val joined: Boolean
)

data class Member(
    val id: String,
    val name: String,
    val image: String?,
    val role: Int
)

data class UserProfileData(
    val id: String,
    val name: String,
    val image: String?,
    val bio: String,
    val following: Boolean,
    val followers: List<UserCard>,
    val follows: List<UserCard>
)

/** Selected user id/name passed to the user profile screen. */
object UserNav {
    @Volatile var id: String = ""
    @Volatile var name: String = ""
}

data class GrabLogEntry(
    val at: String,
    val result: String,
    val detail: String
)

data class GrabberState(
    val enabled: Boolean,
    val strategy: String,
    val grabbedTotal: Int,
    val watching: Int,
    val groups: Int,
    val lastGrab: String,
    val log: List<GrabLogEntry>
)
