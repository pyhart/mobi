package com.mobi.app.data

data class ChatSummary(
    val conversationId: String,
    val name: String,
    val lastText: String,
    val time: String,
    val unread: Int,
    val isGroup: Boolean,
    val kind: String = "dm"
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
    val boxId: String?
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
