package net.prototux.aare.car

/**
 * The phone's test location providers, as [PhoneLocationOwner] needs them. The real one
 * (LocationManagerProviders, in [PhoneLocationFeed]'s file) is a thin wrapper around LocationManager
 * and only runs on a device; a refusal is thrown, and the caller decides what it means.
 */
internal interface TestProviders<L> {
    /** Adds [provider] as a test provider and enables it. */
    fun add(provider: String)

    /** Gives [provider] the car's [fix]. */
    fun setLocation(provider: String, fix: L)

    fun remove(provider: String)
}

/**
 * Which car session's feed has the phone's test providers on. The providers belong to the phone,
 * not to a session, so the set of those that are on is kept once for the process: a session that
 * ends late, after a newer one took them, removes nothing, and the newer one's end removes them.
 *
 * One lock for all its feeds: a fix can come on any thread, and two sessions' threads meet here.
 */
internal class PhoneLocationOwner {
    /** The providers that are on, and the feed that took them last. */
    private val on = OwnedSlot<Set<String>>()

    /**
     * One session's feed. [mayMock] says whether Android lets AARE add test providers at all;
     * [warn] takes what would otherwise be lost (a refused provider).
     */
    fun <L> feed(
        api: TestProviders<L>,
        providers: List<String>,
        mayMock: () -> Boolean,
        warn: (String, Throwable?) -> Unit,
    ): Feed<L> = Feed(api, providers, mayMock, warn)

    inner class Feed<L> internal constructor(
        private val api: TestProviders<L>,
        private val providers: List<String>,
        private val mayMock: () -> Boolean,
        private val warn: (String, Throwable?) -> Unit,
    ) {
        /** This feed added the providers and hasn't stopped since. */
        private var started = false
        private var failed = false
        /** The session ended ([close]): a fix still on its way from the car mustn't add the providers again. */
        private var closed = false

        /** A new car fix (any thread). */
        fun push(fix: L) {
            synchronized(this@PhoneLocationOwner) {
                if (failed || closed) return
                if (!started) {
                    start()
                    // Refused: what an older feed has on is not this one's to feed.
                    if (!started) return
                }
                for (p in on.value.orEmpty()) {
                    runCatching { api.setLocation(p, fix) }.onFailure { warn("setTestProviderLocation $p", it) }
                }
            }
        }

        private fun start() {
            // Not the mock location app: Android would refuse each provider. Don't keep trying for every fix.
            if (!mayMock()) {
                warn("not the mock location app: the car's position stays off the phone's providers", null)
                failed = true
                return
            }
            val added = HashSet<String>()
            for (p in providers) {
                runCatching {
                    api.add(p)
                    added += p
                }.onFailure { warn("addTestProvider $p", it) }
            }
            // Refused all the same: don't keep trying for every fix.
            if (added.isEmpty()) {
                failed = true
                return
            }
            // With those an earlier feed left on: this feed's end is the one that removes them now.
            on.set(this, HashSet(on.value.orEmpty()).apply { addAll(added) })
            started = true
        }

        fun stop() {
            synchronized(this@PhoneLocationOwner) {
                started = false
                failed = false
                val mine = on.valueOf(this) ?: return
                for (p in mine) runCatching { api.remove(p) }
                on.clear(this)
            }
        }

        /** The session is over: [stop], and later fixes are ignored. */
        fun close() {
            synchronized(this@PhoneLocationOwner) {
                closed = true
                stop()
            }
        }
    }

    companion object {
        /** Removes [providers] whether or not a feed of this process added them (a crashed one did). */
        fun recover(api: TestProviders<*>, providers: List<String>) {
            for (p in providers) runCatching { api.remove(p) }
        }
    }
}
