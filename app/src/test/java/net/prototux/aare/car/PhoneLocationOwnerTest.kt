package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which session's feed adds, feeds and removes the phone's test providers. */
class PhoneLocationOwnerTest {
    private val providers = listOf("gps", "network", "fused")
    /** The providers in the order a feed goes through those that are on (a hash set's, as before). */
    private val on = HashSet(providers).toList()

    private val calls = ArrayList<String>()
    private val warnings = ArrayList<String>()
    private var mayMock = true
    private val refused = HashSet<String>()

    private val api = object : TestProviders<String> {
        override fun add(provider: String) {
            calls += "add $provider"
            if (provider in refused) throw SecurityException(provider)
        }

        override fun setLocation(provider: String, fix: String) {
            calls += "set $provider $fix"
        }

        override fun remove(provider: String) {
            calls += "remove $provider"
        }
    }

    private val owner = PhoneLocationOwner()

    private fun feed() = owner.feed(api, providers, { mayMock }) { message, _ -> warnings += message }

    private fun added(from: List<String> = providers) = from.map { "add $it" }
    private fun set(fix: String, to: List<String> = on) = to.map { "set $it $fix" }
    private fun removed(from: List<String> = on) = from.map { "remove $it" }

    /** The calls since the last look. */
    private fun taken(): List<String> = calls.toList().also { calls.clear() }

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
        taken()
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
     * Known gap (docs/decisions.md): a replaced session that stops sharing and shares again before
     * its teardown takes the providers back, and its end then removes them although the new
     * session still feeds. Pinned here so the step that closes the gap shows as a test change.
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

    // After a crash.

    @Test fun recoverRemovesEachProviderOnce() {
        PhoneLocationOwner.recover(api, providers)
        assertEquals(providers.map { "remove $it" }, taken())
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
        assertEquals(providers.map { "remove $it" }, taken())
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
