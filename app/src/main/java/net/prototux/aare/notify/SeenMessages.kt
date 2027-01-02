package net.prototux.aare.notify

/**
 * What was last seen of each conversation, by notification key (the newest [MAX] of them).
 *
 * Apps re-post the whole conversation on every change: after the user's own reply, when marked
 * read, or just refreshed. Only a last message other than the one already seen is news (not
 * "newer": senders' clocks differ). Main thread.
 */
internal class SeenMessages {
    private val seen = object : LinkedHashMap<String, List<Conversation.Line>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Conversation.Line>>?) = size > MAX
    }

    /**
     * What is new in the conversation [key], now [lines] (oldest first, at least one); all of it is
     * seen from here on. Empty when its last message was seen already. Otherwise that one, after
     * the ones just before it that came in the same update: back to one seen before, one the user
     * wrote (who had read what came before it) or one from before [sinceMs]. Words seen before end
     * it whatever their time, as older apps give all their messages the time of the last.
     */
    fun news(key: String, lines: List<Conversation.Line>, sinceMs: Long): List<Conversation.Line> {
        val last = lines.last()
        val before = seen[key]
        val prev = before?.last()
        if (prev != null && last.timeMs == prev.timeMs && last.text == prev.text && last.sender == prev.sender) return emptyList()
        seen[key] = lines
        return lines.dropLast(1).takeLastWhile { l ->
            !l.fromUser && l.timeMs >= sinceMs && before.orEmpty().none { it.text == l.text && it.sender == l.sender }
        } + last
    }

    private companion object {
        const val MAX = 256
    }
}

/**
 * New messages as one text to read aloud: each sender's name once, before what they wrote. The
 * last [MAX_TOGETHER] of them, like a conversation read aloud.
 */
internal fun spokenTogether(news: List<Conversation.Line>): String {
    var sender = ""
    return news.takeLast(MAX_TOGETHER).joinToString(". ") { l ->
        val named = l.sender.isNotEmpty() && l.sender != sender
        sender = l.sender
        if (named) "${l.sender}. ${l.text}" else l.text
    }
}

/** New messages as one banner text: a line each, with the sender's name when there are [several]. */
internal fun shownTogether(news: List<Conversation.Line>, several: Boolean): String =
    news.takeLast(MAX_TOGETHER).joinToString("\n") { if (several && it.sender.isNotEmpty()) "${it.sender}: ${it.text}" else it.text }

/** How many messages are read aloud at once. */
internal const val MAX_TOGETHER = 5
