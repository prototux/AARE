package net.prototux.aare.home

/**
 * Keeps secrets out of the connection log, which users copy into bug reports: header values that
 * carry credentials, passwords and tokens in URLs, and webhook ids (anyone who knows one can call
 * the webhook). Many services (Discord, Telegram, IFTTT, ntfy…) put the credential anywhere in the
 * path, so in the log a URL keeps its host only ([logUrl]).
 */
object Redact {
    const val MASK = "***"

    private val SECRET_WORDS = listOf("auth", "token", "key", "secret", "password", "passwd", "cookie", "session", "signature")

    /** A header or query parameter whose value is a credential. */
    fun isSecretName(name: String): Boolean {
        val n = name.lowercase()
        return SECRET_WORDS.any { it in n }
    }

    fun header(h: Header): String = "${h.name}: ${if (isSecretName(h.name)) MASK else h.value}"

    /** [url] with its user info, secret query values and webhook id masked. */
    fun url(url: String): String {
        var u = url
        // user:password@host
        u = u.replace(Regex("^([a-zA-Z][a-zA-Z0-9+.-]*://)[^/@?#]*@"), "$1$MASK@")
        u = webhooks(u)
        val q = u.indexOf('?')
        if (q >= 0) {
            val fragment = u.indexOf('#', q).let { if (it < 0) u.length else it }
            val params = u.substring(q + 1, fragment).split('&').joinToString("&") { p ->
                val eq = p.indexOf('=')
                if (eq > 0 && isSecretName(p.substring(0, eq))) p.substring(0, eq + 1) + MASK else p
            }
            u = u.substring(0, q + 1) + params + u.substring(fragment)
        }
        return u
    }

    /**
     * [url] for the log: the server, and the path only when it is one known to hold no secret (a
     * Home Assistant entity or service). A query or fragment goes too: it may hold anything.
     */
    fun logUrl(url: String): String {
        val u = url(url)
        val (server, rest) = split(u)
        val path = rest.substringBefore('#').substringBefore('?')
        return server + when {
            !SAFE_PATH.matches(path) -> "/$MASK"
            path.length < rest.length -> "$path?$MASK"
            else -> path
        }
    }

    /** What of [url] must not turn up in the log inside an error message either: its path and query, or null if they are harmless. */
    fun secretPath(url: String): String? = split(url.trim()).second.takeUnless(SAFE_PATH::matches)

    /** The server ("" for an address relative to the base URL) and what follows it. */
    private fun split(url: String): Pair<String, String> {
        // Only a scheme at the very start: a query can quote another URL.
        val scheme = SCHEME.find(url)?.value?.length
        val from = if (scheme == null) 0 else url.indexOfAny(charArrayOf('/', '?', '#'), scheme).let { if (it < 0) url.length else it }
        return url.substring(0, from) to url.substring(from)
    }

    private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val SAFE_PATH = Regex("/?|/api/(states|services)/[A-Za-z0-9_./-]+|/api/webhook/\\*{3}")

    /** Webhook ids (`/api/webhook/<id>`) anywhere in [text] masked. */
    fun webhooks(text: String): String = text.replace(WEBHOOK, "$1$MASK")

    private val WEBHOOK = Regex("(/api/webhook/)[^/?#\\s]+")

    /** Any occurrence of the known [secrets] in [text] (an error message quoting a URL…), masked. */
    fun text(text: String, secrets: Collection<String>): String =
        secrets.filter { it.length >= 4 }.sortedByDescending { it.length }.fold(text) { t, s -> t.replace(s, MASK) }
}
