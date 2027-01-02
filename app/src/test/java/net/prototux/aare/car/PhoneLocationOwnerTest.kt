package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which session's feed adds, feeds and removes the phone's test providers. */
class PhoneLocationOwnerTest {
    private val providers = listOf("gps", "network", "fused")
    /** The providers that are on. A feed goes through them in a hash set's order, which [taken] takes out. */
    private val on = providers.sorted()

    private val calls = ArrayList<String>()
    private val warnings = ArrayList<String>()
    private var mayMock = true
    private val refused = HashSet<String>()
    private val refusedFixes = HashSet<String>()
    private val refusedRemovals = HashSet<String>()

    private val api = object : TestProviders<String> {
        override fun add(provider: String) {
            calls += "add $provider"
            if (provider in refused) throw SecurityException(provider)
        }

        override fun setLocation(provider: String, fix: String) {
            calls += "set $provider $fix"
            if (provider in refusedFixes) throw SecurityException(provider)
        }

        override fun remove(provider: String) {
            calls += "remove $provider"
            if (provider in refusedRemovals) throw IllegalArgumentException(provider)
        }
    }

    private val owner = PhoneLocationOwner()

    private fun feed() = owner.feed(api, providers, { mayMock }) { message, _ -> warnings += message }

    private fun added(from: List<String> = providers) = from.map { "add $it" }
    private fun set(fix: String, to: List<String> = on) = to.map { "set $it $fix" }
    private fun removed(from: List<String> = on) = from.map { "remove $it" }

    /**
     * The calls since the last look. Adding follows the feed's list, so its order is kept; one fix
     * set on, or one removal of, the providers that are on is sorted by provider.
     */
    private fun taken(): List<String> {
        val out = ArrayList<String>()
        var from = 0
        for (i in 1..calls.size) {
            if (i < calls.size && run(calls[i]) != null && run(calls[i]) == run(calls[from])) continue
            out += calls.subList(from, i).sorted()
            from = i
        }
        calls.clear()
        return out
    }

    /** What a call shares with the others of its run: the verb and the fix. Null for an add, which stays alone. */
    private fun run(call: String): String? {
        val words = call.split(" ")
        return if (words[0] == "add") null else words[0] + words.drop(2)
    }

    // One session at a time: as before.

    @Test fun aSessionAddsTheProvidersAtItsFirstFixAndRemovesThemAtItsEnd() {
        val a = feed()
        assertEquals(emptyList<String>(), taken())
        a.push("1")
        a.push("2")
        a.close()
        assertEquals(added() + set("1") + set("2") + removed(), taken())
    }

    @Test fun aFixAfterTheEndIsIgnored() {
        val a = feed()
        a.push("1")
        a.close()
        taken()
        a.push("2")
        assertEquals(emptyList<String>(), taken())
    }

    @Test fun aSessionWithoutAFixRemovesNothing() {
        val a = feed()
        a.stop()
        a.close()
        assertEquals(emptyList<String>(), taken())
    }

    @Test fun aStoppedFeedAddsTheProvidersAgainAtTheNextFix() {
        val a = feed()
        a.push("1")
        a.stop()
        a.push("2")
        assertEquals(added() + set("1") + removed() + added() + set("2"), taken())
    }

    @Test fun notTheMockLocationAppIsFoundOutOnce() {
        mayMock = false
        val a = feed()
        a.push("1")
        a.push("2")
        a.close()
        assertEquals(emptyList<String>(), taken())
        assertEquals(1, warnings.size)
    }

    /** As before: a stop forgets the refusal, so sharing switched off and on again tries again. */
    @Test fun aStopLetsARefusedFeedTryAgain() {
        mayMock = false
        val a = feed()
        a.push("1")
        a.stop()
        mayMock = true
        a.push("2")
        assertEquals(added() + set("2"), taken())
    }

    @Test fun everyProviderRefusedIsTriedOnce() {
        refused += providers
        val a = feed()
        a.push("1")
        a.push("2")
        a.close()
        assertEquals(added(), taken())
        assertEquals(providers.map { "addTestProvider $it" }, warnings)
    }

    @Test fun aRefusedProviderIsLeftOut() {
        refused += "network"
        val a = feed()
        a.push("1")
        a.close()
        val rest = on - "network"
        assertEquals(added() + set("1", rest) + removed(rest), taken())
    }

    /** As before: a refused fix is logged, and the other providers still get it. */
    @Test fun aRefusedFixStillReachesTheOtherProviders() {
        refusedFixes += "network"
        val a = feed()
        a.push("1")
        assertEquals(added() + set("1"), taken())
        assertEquals(listOf("setTestProviderLocation network"), warnings)
    }

    /** As before: a refused removal doesn't keep the others on, and the feed starts over afterwards. */
    @Test fun aRefusedRemovalStillRemovesTheOthers() {
        refusedRemovals += on.first()
        val a = feed()
        a.push("1")
        a.stop()
        a.push("2")
        assertEquals(added() + set("1") + removed() + added() + set("2"), taken())
    }

    // An old session that ends after a new one started.

    @Test fun anOldSessionsEndLeavesTheNewSessionsProviders() {
        val a = feed()
        val b = feed()
        a.push("a1")
        b.push("b1")
        // As before: the new feed adds the providers itself, and both feed them until the old one ends.
        assertEquals(added() + set("a1") + added() + set("b1"), taken())

        a.close()
        assertEquals(emptyList<String>(), taken())
        b.push("b2")
        assertEquals(set("b2"), taken())

        b.close()
        assertEquals(removed(), taken())
    }

    @Test fun anOldSessionThatStopsSharingLeavesTheNewSessionsProviders() {
        val a = feed()
        val b = feed()
        a.push("a1")
        b.push("b1")
        taken()
        a.stop()
        b.push("b2")
        assertEquals(set("b2"), taken())
    }

    /** As before, while both run: the old session's late fixes still reach the providers. */
    @Test fun anOldSessionsLateFixIsStillSet() {
        val a = feed()
        val b = feed()
        a.push("a1")
        b.push("b1")
        taken()
        a.push("a2")
        assertEquals(set("a2"), taken())
    }

    @Test fun theOldSessionRemovesThemWhileTheNewOneHasNoFixYet() {
        val a = feed()
        val b = feed()
        a.push("a1")
        a.close()
        assertEquals(added() + set("a1") + removed(), taken())
        b.push("b1")
        b.close()
        assertEquals(added() + set("b1") + removed(), taken())
    }

    @Test fun aNewSessionThatIsRefusedLeavesThemToTheOldOne() {
        val a = feed()
        val b = feed()
        a.push("a1")
        refused += providers
        b.push("b1")
        // As before: a refused feed sets nothing, also not on what the old one has on.
        assertEquals(added() + set("a1") + added(), taken())
        b.push("b2")
        a.close()
        assertEquals(removed(), taken())
    }

    /** The new feed's end removes every provider that is on, also one only the old feed could add. */
    @Test fun theNewSessionAlsoRemovesWhatOnlyTheOldOneAdded() {
        val a = feed()
        val b = feed()
        a.push("a1")
        refused += "network"
        b.push("b1")
        a.close()
        taken()
        b.close()
        assertEquals(removed(), taken())
    }

    /**
     * Known gap: a session only learns in its teardown that it was replaced. One that stops sharing
     * and shares again before takes the providers back, and its end then removes them although the
     * new session still feeds. Pinned here so the step that closes the gap shows as a test change.
     */
    @Test fun knownGapAnOldSessionThatSharesAgainRemovesTheNewSessionsProviders() {
        val a = feed()
        val b = feed()
        a.push("a1")
        b.push("b1")
        a.stop()
        a.push("a2")
        taken()
        a.close()
        assertEquals(removed(), taken())
        b.push("b2")
        assertEquals(emptyList<String>(), taken())
    }

    /**
     * The same gap without a stop: the providers go to the feed that added them last, which is the
     * old session's when its first fix comes after the new session's.
     */
    @Test fun knownGapAnOldSessionsLateFirstFixTakesTheNewSessionsProviders() {
        val a = feed()
        val b = feed()
        b.push("b1")
        a.push("a1")
        taken()
        a.close()
        assertEquals(removed(), taken())
        b.push("b2")
        assertEquals(emptyList<String>(), taken())
    }

    /**
     * Known gap, as before but silent now: the new session ends first and removes the providers;
     * the old one, still running, doesn't add them again and its fixes are dropped.
     */
    @Test fun knownGapTheNewSessionEndingFirstLeavesTheOldOneWithoutProviders() {
        val a = feed()
        val b = feed()
        a.push("a1")
        b.push("b1")
        taken()
        b.close()
        assertEquals(removed(), taken())
        a.push("a2")
        a.close()
        assertEquals(emptyList<String>(), taken())
        assertEquals(emptyList<String>(), warnings)
    }

    // After a crash.

    @Test fun recoverRemovesEachProviderOnce() {
        PhoneLocationOwner.recover(api, providers)
        assertEquals(removed(), taken())
    }

    /** A refused removal (the provider was not left on) doesn't keep the others on. */
    @Test fun recoverGoesOnAfterARefusal() {
        val refusing = object : TestProviders<String> by api {
            override fun remove(provider: String) {
                api.remove(provider)
                throw IllegalArgumentException(provider)
            }
        }
        PhoneLocationOwner.recover(refusing, providers)
        assertEquals(removed(), taken())
    }

    @Test fun aSessionAfterRecoverIsUnchanged() {
        PhoneLocationOwner.recover(api, providers)
        taken()
        val a = feed()
        a.push("1")
        a.close()
        assertEquals(added() + set("1") + removed(), taken())
    }
}
