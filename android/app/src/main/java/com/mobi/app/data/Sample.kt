package com.mobi.app.data

object Sample {

    val chats = listOf(
        ChatSummary("g1", "Dark Forums", "A treasure box appeared", "15:32", 3, true, "group"),
        ChatSummary("g2", "Novel Readers", "See you next chapter", "14:20", 1, true, "group"),
        ChatSummary("u1", "Suzanne", "Sounds great", "13:17", 0, false, "dm"),
        ChatSummary("u2", "Rogelio", "Thanks for the help", "12:48", 2, false, "dm"),
        ChatSummary("g3", "Weekend Plans", "Gift dropped in chat", "11:53", 5, true, "group"),
        ChatSummary("u3", "Kevin M", "Hello from Kevin", "11:28", 0, false, "dm"),
        ChatSummary("g4", "Comic Fans", "New episode is live", "10:12", 0, true, "group"),
        ChatSummary("u4", "Kareen", "See you soon", "09:45", 1, false, "dm")
    )

    val alerts = listOf(
        AlertItem(1, "New follower", "Aiden started following you", "15:40"),
        AlertItem(2, "Likes", "Your comment received 12 likes", "14:05"),
        AlertItem(3, "Comments", "Someone replied to your comment", "12:30"),
        AlertItem(4, "Request approved", "Your group request was approved", "10:10"),
        AlertItem(5, "Level up", "You reached level 7", "08:55")
    )

    fun thread(name: String) = listOf(
        ChatMessage(1, false, name, "Hey, are you reading the new chapter?", "13:02", null),
        ChatMessage(2, true, "Me", "Not yet, starting now", "13:03", null),
        ChatMessage(3, false, name, "A treasure box just dropped", "13:05", "61410063"),
        ChatMessage(4, true, "Me", "Grabber should catch it", "13:05", null),
        ChatMessage(5, false, name, "Nice, it worked", "13:06", null)
    )

    val continueReading = listOf(
        ComicCard("c1", "Episode 14", "Chapter 212", 0xFFFF7D54),
        ComicCard("c2", "Episode 3", "Chapter 48", 0xFF6C8CFF),
        ComicCard("c3", "Episode 27", "Chapter 90", 0xFF53C7A0)
    )

    val forYou = listOf(
        ComicCard("f1", "Daily Pick", "Fantasy", 0xFFFFB199),
        ComicCard("f2", "Trending", "Romance", 0xFFB39DFF),
        ComicCard("f3", "New", "Action", 0xFF7FD1C1),
        ComicCard("f4", "Editor", "Drama", 0xFFFFC978),
        ComicCard("f5", "Rising", "Comedy", 0xFF9AD0FF),
        ComicCard("f6", "Classic", "Mystery", 0xFFF59BC0)
    )

    val grabber = GrabberState(
        enabled = false,
        strategy = "instant",
        grabbedTotal = 0,
        watching = 0,
        groups = 0,
        lastGrab = "none yet",
        log = listOf(
            GrabLogEntry("15:32", "grabbed", "Box 61410063 first slot, 6 Points"),
            GrabLogEntry("14:11", "missed", "Box already fully claimed"),
            GrabLogEntry("12:40", "grabbed", "Box 61399120 last slot, 10 Coins")
        )
    )
}
