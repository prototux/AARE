package net.prototux.aare.notify

/**
 * The last message seen in each conversation, by notification key (the newest [MAX] of them).
 *
 * Apps re-post the whole conversation on every change: after the user's own reply, when marked
 * read, or just refreshed. Only a last message other than the one already seen is news (not
 * "newer": senders' clocks differ). Main thread.
 */
internal class SeenMessages {
    private val last = object : LinkedHashMap<String, Conversation.Line>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Conversation.Line>?) = size > MAX
    }

    /** Whether [line], now the last message of [key], wasn't seen yet; it is from here on. */
    fun isNews(key: String, line: Conversation.Line): Boolean {
        val prev = last[key]
        if (prev != null && line.timeMs == prev.timeMs && line.text == prev.text && line.sender == prev.sender) return false
        last[key] = line
        return true
    }

    private companion object {
        const val MAX = 256
    }
}
