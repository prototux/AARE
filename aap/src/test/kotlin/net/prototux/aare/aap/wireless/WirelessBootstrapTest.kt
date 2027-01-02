package net.prototux.aare.aap.wireless

import aap_protobuf.aaw.StatusOuterClass.Status
import aap_protobuf.aaw.WifiConnectionStatusOuterClass.WifiConnectionStatus
import aap_protobuf.aaw.WifiInfoResponseOuterClass.WifiInfoResponse
import aap_protobuf.aaw.WifiPing.WifiPingRequest
import aap_protobuf.aaw.WifiStartRequestOuterClass.WifiStartRequest
import aap_protobuf.aaw.WifiStartResponseOuterClass.WifiStartResponse
import aap_protobuf.aaw.WifiVersionRequestOuterClass.WifiProjectionProtocolInfo
import aap_protobuf.aaw.WifiVersionRequestOuterClass.WifiVersionRequest
import aap_protobuf.aaw.WifiVersionRequestOuterClass.WppCarInfo
import aap_protobuf.aaw.WifiVersionResponseOuterClass.WifiVersionResponse
import aap_protobuf.service.wifiprojection.message.AccessPointTypeOuterClass.AccessPointType
import com.google.protobuf.MessageLite
import net.prototux.aare.aap.AapLog
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.Channels
import java.nio.channels.Pipe
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Runs the phone side against a scripted head unit over in-memory pipes. */
class WirelessBootstrapTest {

    /** One direction of the RFCOMM link; closing [output] is the peer hanging up. */
    private class Link {
        private val pipe = Pipe.open()
        val input: InputStream = Channels.newInputStream(pipe.source())
        val output: OutputStream = Channels.newOutputStream(pipe.sink())
    }

    /** The head unit's end of the link. */
    private class FakeHu(private val toPhone: OutputStream, private val fromPhone: InputStream) {
        fun send(id: Int, msg: MessageLite) = writeWppFrame(toPhone, id, msg.toByteArray())
        fun send(vararg frames: Pair<Int, MessageLite>) =
            toPhone.write(frames.fold(ByteArray(0)) { acc, (id, msg) -> acc + encodeWppFrame(id, msg.toByteArray()) })

        fun read(): WppFrame = readWppFrame(fromPhone) ?: throw AssertionError("phone closed the link")

        /** Next frame that is not one of the phone's keepalive pings. */
        fun expect(id: Int): WppFrame {
            var frame = read()
            while (frame.id == WppMessageId.PING_REQUEST && id != WppMessageId.PING_REQUEST) frame = read()
            assertEquals("expected ${WppMessageId.name(id)}, got $frame", id, frame.id)
            return frame
        }

        fun hangUp() = toPhone.close()
    }

    private class Phone(val join: (WifiCredentials) -> JoinResult) : WirelessBootstrap.Listener {
        val credentials = LinkedBlockingQueue<WifiCredentials>()
        /** The reasons of onStartRequest; a queue takes no null, so none is -1. */
        val startReasons = LinkedBlockingQueue<Int>()
        override fun onStartRequest(reason: Int?) = startReasons.put(reason ?: -1)
        val ready = LinkedBlockingQueue<Pair<String, Int>>()
        override fun connectWifi(credentials: WifiCredentials): JoinResult {
            this.credentials.put(credentials)
            return join(credentials)
        }
        override fun onReady(ip: String, port: Int) = ready.put(ip to port)
    }

    private val quiet = object : AapLog {
        override fun i(msg: String) = println("I/wpp: $msg")
        override fun w(msg: String, t: Throwable?) = println("W/wpp: $msg ${t ?: ""}")
        override fun e(msg: String, t: Throwable?) = println("E/wpp: $msg ${t ?: ""}")
    }

    private val huToPhone = Link()
    private val phoneToHu = Link()
    private val hu = FakeHu(huToPhone.output, phoneToHu.input)
    private var bootstrap: WirelessBootstrap? = null
    private var failure: Throwable? = null
    private val finished = CountDownLatch(1)

    private fun start(
        phone: Phone,
        options: WirelessBootstrap.Options = WirelessBootstrap.Options(messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0),
    ): WirelessBootstrap {
        val b = WirelessBootstrap(huToPhone.input, phoneToHu.output, phone, quiet, options)
        bootstrap = b
        thread(name = "phone") {
            try { b.run() } catch (t: Throwable) { failure = t } finally { finished.countDown() }
        }
        return b
    }

    private fun awaitEnd() = assertTrue("bootstrap did not finish", finished.await(5, TimeUnit.SECONDS))

    @After
    fun tearDown() {
        bootstrap?.close()
        runCatching { hu.hangUp() }
    }

    private fun startRequest(ip: String = "10.0.0.1", port: Int = 5288) =
        WifiStartRequest.newBuilder().setIpAddress(ip).setPort(port).build()

    private fun infoResponse(mode: Int = WppSecurityMode.WPA2_PERSONAL, bssid: String = "aa:bb:cc:dd:ee:ff") =
        WifiInfoResponse.newBuilder()
            .setSsid("AndroidAuto-HU").setPassword("secret-passphrase").setBssid(bssid)
            .setSecurityMode(mode).setAccessPointType(AccessPointType.DYNAMIC).build()

    private fun status(frame: WppFrame) = WifiConnectionStatus.parseFrom(frame.payload).status.number

    /** A WPP 4.2 head unit like Google's receiver library, which also offers WPP over TCP. */
    private fun versionRequest() =
        WifiVersionRequest.newBuilder().setMajor(4).setMinor(2)
            .setWppInfo(WifiProjectionProtocolInfo.newBuilder().setIpAddress("0.0.0.0").setPort(1234)).build()

    @Test(timeout = 10_000)
    fun versionAndStartBackToBackLikeOpenauto() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23", gateway = "10.0.0.1") }
        val b = start(phone)

        // openauto writes an empty version request and the start request in one go
        hu.send(WppMessageId.VERSION_REQUEST to WifiVersionRequest.newBuilder().setMajor(4).setMinor(2).build(),
            WppMessageId.START_REQUEST to startRequest(port = 5000))
        val version = WifiVersionResponse.parseFrom(hu.expect(WppMessageId.VERSION_RESPONSE).payload)
        assertEquals(4, version.major)
        assertEquals(2, version.minor)
        assertEquals(WppStatus.SUCCESS, version.status)
        hu.expect(WppMessageId.INFO_REQUEST)
        // answered at once, before there is an address to give
        val start = WifiStartResponse.parseFrom(hu.expect(WppMessageId.START_RESPONSE).payload)
        assertEquals(WppStatus.SUCCESS, start.status.number)
        assertFalse(start.hasIpAddress())

        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        assertEquals(WppStatus.SUCCESS, status(hu.expect(WppMessageId.CONNECTION_STATUS)))
        assertEquals("10.0.0.1" to 5000, phone.ready.poll(2, TimeUnit.SECONDS))

        val credentials = phone.credentials.single()
        assertEquals("AndroidAuto-HU", credentials.ssid)
        assertEquals("secret-passphrase", credentials.password)
        assertEquals("AA:BB:CC:DD:EE:FF", credentials.bssid)
        assertEquals(WifiSecurity.WPA2_PERSONAL, credentials.security)
        assertEquals(AccessPointType.DYNAMIC.number, credentials.accessPointType)
        assertTrue("password must not be logged", "secret" !in credentials.toString())

        // the link is held for the session and keeps answering pings
        assertEquals(WirelessBootstrap.State.READY, b.state)
        val ping = WifiPingRequest.newBuilder().setTimestamp(1234).build()
        hu.send(WppMessageId.PING_REQUEST, ping)
        assertArrayEquals(ping.toByteArray(), hu.expect(WppMessageId.PING_RESPONSE).payload)

        hu.hangUp()
        awaitEnd()
        assertNull(failure)
        assertEquals(WirelessBootstrap.State.DONE, b.state)
    }

    /** Version and start request, credentials, join: up to [WirelessBootstrap.Listener.onReady] with the server at [port]. */
    private fun untilReady(phone: Phone, port: Int = 5000) {
        hu.send(WppMessageId.VERSION_REQUEST to WifiVersionRequest.newBuilder().setMajor(4).setMinor(2).build(),
            WppMessageId.START_REQUEST to startRequest(port = port))
        hu.expect(WppMessageId.VERSION_RESPONSE)
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        hu.expect(WppMessageId.START_RESPONSE)
        hu.expect(WppMessageId.CONNECTION_STATUS)
        assertEquals("10.0.0.1" to port, phone.ready.poll(2, TimeUnit.SECONDS))
    }

    private fun assertSetupRestarted() {
        // Promptly: not after a message timeout (3 s here) or the TCP attempts.
        assertTrue("bootstrap did not end on the restart", finished.await(1, TimeUnit.SECONDS))
        val e = failure as? WirelessBootstrapException ?: throw AssertionError("expected a WirelessBootstrapException, got $failure")
        assertTrue(e.setupRestarted)
        assertFalse(e.whileNegotiating)
        assertEquals(WirelessBootstrap.SETUP_RESTARTED, e.message)
    }

    @Test(timeout = 10_000)
    fun aNewVersionRequestWhileConnectingIsASetupRestart() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23", gateway = "10.0.0.1") }
        val b = start(phone)
        untilReady(phone)

        // The phone is still dialling 10.0.0.1:5000 when the head unit starts over.
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        assertSetupRestarted()
        assertEquals(WirelessBootstrap.State.FAILED, b.state)
        // A TCP connect that comes through now goes to the old setup: the caller drops it.
        assertFalse(b.sessionConnected())
    }

    @Test(timeout = 10_000)
    fun aStartRequestForAnotherPortWhileConnectingIsASetupRestart() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23", gateway = "10.0.0.1") }
        start(phone)
        untilReady(phone, port = 5000)

        // The same server again changes nothing...
        hu.send(WppMessageId.START_REQUEST, startRequest(port = 5000))
        assertFalse("the same server again ended the attempt", finished.await(300, TimeUnit.MILLISECONDS))
        // ...another one is a new setup.
        hu.send(WppMessageId.START_REQUEST, startRequest(port = 5001))
        assertSetupRestarted()
    }

    @Test(timeout = 10_000)
    fun newRequestsOnceTheSessionIsUpAreIgnored() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23", gateway = "10.0.0.1") }
        val b = start(phone)
        untilReady(phone)
        assertTrue(b.sessionConnected())

        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.send(WppMessageId.START_REQUEST, startRequest(port = 5001))
        assertFalse("a request during the session ended it", finished.await(300, TimeUnit.MILLISECONDS))
        // Nothing answered, the link still held: the next frame is the answer to this ping.
        val ping = WifiPingRequest.newBuilder().setTimestamp(2).build()
        hu.send(WppMessageId.PING_REQUEST, ping)
        assertArrayEquals(ping.toByteArray(), hu.expect(WppMessageId.PING_RESPONSE).payload)
        assertEquals(WirelessBootstrap.State.READY, b.state)

        hu.hangUp()
        awaitEnd()
        assertNull(failure)
        assertEquals(WirelessBootstrap.State.DONE, b.state)
    }

    /**
     * Nothing was sent since: the phone's next frame is the answer to a ping. Pings overtake what is
     * still queued, so first see that the phone got to the message in question.
     */
    private fun assertNothingSent() {
        val ping = WifiPingRequest.newBuilder().setTimestamp(3).build()
        hu.send(WppMessageId.PING_REQUEST, ping)
        assertArrayEquals(ping.toByteArray(), hu.expect(WppMessageId.PING_RESPONSE).payload)
    }

    private fun startRequestWith(reason: Int) = startRequest().toBuilder().setReason(reason).build()

    @Test(timeout = 10_000)
    fun aStartRequestDuringTheSessionIsReportedWithItsReason() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23", gateway = "10.0.0.1") }
        val b = start(phone)
        untilReady(phone)
        // The setup's own request, repeated before the TCP connection is up, is no wish of its own.
        hu.send(WppMessageId.START_REQUEST, startRequest(port = 5000))
        assertNull(phone.startReasons.poll(200, TimeUnit.MILLISECONDS))
        assertTrue(b.sessionConnected())

        hu.send(WppMessageId.START_REQUEST, startRequestWith(WppStartReason.AUTO_LAUNCH))
        hu.send(WppMessageId.START_REQUEST, startRequestWith(WppStartReason.USER_REQUEST))
        hu.send(WppMessageId.START_REQUEST, startRequest())
        assertEquals(WppStartReason.AUTO_LAUNCH, phone.startReasons.poll(2, TimeUnit.SECONDS))
        assertEquals(WppStartReason.USER_REQUEST, phone.startReasons.poll(2, TimeUnit.SECONDS))
        assertEquals("no reason in the message", -1, phone.startReasons.poll(2, TimeUnit.SECONDS))
        assertNothingSent()
        assertEquals(1L, finished.count)
    }

    @Test(timeout = 10_000)
    fun aStartRequestThatIsTakenIsAnsweredAndEndsTheRun() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23", gateway = "10.0.0.1") }
        val b = start(phone)
        untilReady(phone)
        b.sessionConnected()
        hu.send(WppMessageId.START_REQUEST, startRequestWith(WppStartReason.USER_REQUEST))
        phone.startReasons.poll(2, TimeUnit.SECONDS)

        b.acceptStart()
        val answer = WifiStartResponse.parseFrom(hu.expect(WppMessageId.START_RESPONSE).payload)
        assertEquals(WppStatus.SUCCESS, answer.status.number)
        assertFalse(answer.hasIpAddress())
        awaitEnd()
        assertNull(failure)
        assertEquals(WirelessBootstrap.State.DONE, b.state)
    }

    @Test(timeout = 10_000)
    fun aVersionRequestIsAnsweredOnceTheSessionIsOver() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23", gateway = "10.0.0.1") }
        val b = start(phone)
        untilReady(phone)
        b.sessionConnected()
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.send(WppMessageId.START_REQUEST, startRequestWith(WppStartReason.AUTO_LAUNCH))
        assertEquals(WppStartReason.AUTO_LAUNCH, phone.startReasons.poll(2, TimeUnit.SECONDS))
        assertNothingSent()

        b.sessionOver()
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        hu.send(WppMessageId.START_REQUEST, startRequestWith(WppStartReason.USER_REQUEST))
        assertEquals(WppStartReason.USER_REQUEST, phone.startReasons.poll(2, TimeUnit.SECONDS))
        assertNothingSent()
    }

    @Test(timeout = 10_000)
    fun bareStartRequestLikeTheDongle() {
        val joinStarted = CountDownLatch(1)
        val phone = Phone { joinStarted.countDown(); Thread.sleep(500); JoinResult.Joined() }
        start(phone, WirelessBootstrap.Options(messageTimeoutMs = 3_000, keepaliveIntervalMs = 100, frameGapMs = 0))

        hu.send(WppMessageId.START_REQUEST, startRequest(ip = "192.168.4.1"))
        // the dongle aborts unless the very next frame is the info request
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse(mode = WppSecurityMode.WPA2_WPA3_PERSONAL, bssid = ""))
        assertTrue(joinStarted.await(2, TimeUnit.SECONDS))
        // then it reads two frames, whatever they are (here the start response and a keepalive ping), and hangs up
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        assertEquals(WppMessageId.PING_REQUEST, hu.read().id)
        hu.hangUp()

        // losing the link after the credentials is not fatal: the TCP connect is what matters
        assertEquals("192.168.4.1" to 5288, phone.ready.poll(3, TimeUnit.SECONDS))
        awaitEnd()
        assertNull(failure)
        val credentials = phone.credentials.single()
        assertNull(credentials.bssid)
        assertEquals(WifiSecurity.WPA2_WPA3_PERSONAL, credentials.security)
    }

    @Test(timeout = 10_000)
    fun unsolicitedCredentialsSkipTheInfoRequest() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.5") }
        start(phone)

        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        hu.send(WppMessageId.START_REQUEST, startRequest())
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        assertEquals(WppMessageId.CONNECTION_STATUS, hu.read().id)
        assertEquals("10.0.0.1" to 5288, phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun pingsAreAnsweredWhileJoining() {
        val release = CountDownLatch(1)
        val phone = Phone { release.await(); JoinResult.Joined() }
        start(phone)

        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.expect(WppMessageId.START_RESPONSE)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        phone.credentials.take()
        hu.send(WppMessageId.PING_REQUEST, WifiPingRequest.newBuilder().setTimestamp(42).build())
        assertEquals(42, WifiPingRequest.parseFrom(hu.expect(WppMessageId.PING_RESPONSE).payload).timestamp)
        release.countDown()
        hu.expect(WppMessageId.CONNECTION_STATUS)
    }

    @Test(timeout = 10_000)
    fun joinFailureIsReportedAndNothingIsStarted() {
        val phone = Phone { JoinResult.Failed(WppStatus.PHONE_WIFI_DISABLED, "Wi-Fi is off") }
        start(phone)

        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.expect(WppMessageId.START_RESPONSE)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        // that the start was taken says nothing about the network: only this does
        val frame = hu.read()
        assertEquals(WppMessageId.CONNECTION_STATUS, frame.id)
        val connectionStatus = WifiConnectionStatus.parseFrom(frame.payload)
        assertEquals(WppStatus.PHONE_WIFI_DISABLED, connectionStatus.status.number)
        // a text for the driver, not ours
        assertEquals(WirelessBootstrap.PHONE_WIFI_DISABLED_MESSAGE, connectionStatus.errorMessage)

        awaitEnd()
        val e = failure as WirelessBootstrapException
        assertEquals(WppStatus.PHONE_WIFI_DISABLED, e.status)
        assertFalse("a Wi-Fi problem on the phone isn't the car not being ready", e.whileNegotiating)
        assertFalse("nor one that waiting solves", e.joinFailed)
        assertNull(phone.ready.poll())
        assertNull("the phone closes the link after a failure", readWppFrame(phoneToHu.input))
    }

    @Test(timeout = 10_000)
    fun otherJoinFailuresCarryNoErrorText() {
        start(Phone { JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "no address on \"AndroidAuto-HU\" after 40 s") })
        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.expect(WppMessageId.START_RESPONSE)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        val connectionStatus = WifiConnectionStatus.parseFrom(hu.expect(WppMessageId.CONNECTION_STATUS).payload)
        assertEquals(WppStatus.WIFI_NETWORK_UNAVAILABLE, connectionStatus.status.number)
        assertFalse(connectionStatus.hasErrorMessage())
        awaitEnd()
        assertTrue("the car's network may come up later", (failure as WirelessBootstrapException).joinFailed)
    }

    @Test(timeout = 10_000)
    fun badPortIsReportedAsAConnectionStatus() {
        start(Phone { throw AssertionError("must not try to join") })
        hu.send(WppMessageId.START_REQUEST, startRequest(port = 70_000))
        // a WifiConnectionStatus, not a WifiStartResponse
        assertEquals(WppStatus.INVALID_HOST, status(hu.expect(WppMessageId.CONNECTION_STATUS)))
        awaitEnd()
        assertEquals(WppStatus.INVALID_HOST, (failure as WirelessBootstrapException).status)
    }

    @Test(timeout = 10_000)
    fun portZeroIsNotRefusedBelowWpp45() {
        val phone = Phone { JoinResult.Joined() }
        start(phone)
        hu.send(WppMessageId.START_REQUEST, startRequest(port = 0))
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        assertEquals("10.0.0.1" to 0, phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun connectionStatusAlsoForWpp45HeadUnits() {
        val phone = Phone { JoinResult.Joined() }
        start(phone)
        hu.send(WppMessageId.VERSION_REQUEST to WifiVersionRequest.newBuilder().setMajor(4).setMinor(5).build(),
            WppMessageId.START_REQUEST to startRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        hu.expect(WppMessageId.START_RESPONSE)
        assertEquals(WppStatus.SUCCESS, status(hu.expect(WppMessageId.CONNECTION_STATUS)))
        assertNotNull(phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun quotesAroundCredentialsAreStrippedBelowWpp45() {
        val phone = Phone { JoinResult.Joined() }
        start(phone)
        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse().toBuilder().setSsid("\"My Car\"").setPassword("\"pass\"word\"").build())
        val credentials = phone.credentials.poll(2, TimeUnit.SECONDS)!!
        assertEquals("My Car", credentials.ssid)
        assertEquals("pass\"word", credentials.password)
    }

    @Test(timeout = 10_000)
    fun quotedCredentialsAreTriedAsSentWhenTheUnquotedOnesFail() {
        val phone = Phone { c -> if (c.ssid.startsWith('"')) JoinResult.Joined() else JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "not found") }
        start(phone)
        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse().toBuilder().setSsid("\"My Car\"").setPassword("\"pw-in-quotes\"").build())
        assertEquals("My Car", phone.credentials.poll(2, TimeUnit.SECONDS)!!.ssid)
        val second = phone.credentials.poll(2, TimeUnit.SECONDS)!!
        assertEquals("\"My Car\"", second.ssid)
        assertEquals("\"pw-in-quotes\"", second.password)
        hu.expect(WppMessageId.START_RESPONSE)
        assertEquals(WppStatus.SUCCESS, status(hu.expect(WppMessageId.CONNECTION_STATUS)))
        assertNotNull(phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun unquotedCredentialsAreTriedOnlyOnce() {
        val phone = Phone { JoinResult.Failed(WppStatus.WIFI_NETWORK_UNAVAILABLE, "not found") }
        start(phone)
        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.expect(WppMessageId.START_RESPONSE)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        assertEquals(WppStatus.WIFI_NETWORK_UNAVAILABLE, status(hu.expect(WppMessageId.CONNECTION_STATUS)))
        awaitEnd()
        assertEquals("credentials without quotes are not tried twice", 1, phone.credentials.size)
    }

    @Test(timeout = 10_000)
    fun quotesAreKeptFromWpp45HeadUnits() {
        val phone = Phone { JoinResult.Joined() }
        start(phone)
        hu.send(WppMessageId.VERSION_REQUEST to WifiVersionRequest.newBuilder().setMajor(5).setMinor(0).build(),
            WppMessageId.START_REQUEST to startRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse().toBuilder().setSsid("\"My Car\"").build())
        assertEquals("\"My Car\"", phone.credentials.poll(2, TimeUnit.SECONDS)!!.ssid)
    }

    @Test
    fun unquoteRemovesOnePairOnly() {
        assertEquals("a", WirelessBootstrap.unquoted("\"a\""))
        assertEquals("\"a\"", WirelessBootstrap.unquoted("\"\"a\"\""))
        assertEquals("", WirelessBootstrap.unquoted("\"\""))
        assertEquals("\"", WirelessBootstrap.unquoted("\""))
        assertEquals("\"a", WirelessBootstrap.unquoted("\"a"))
    }

    @Test(timeout = 10_000)
    fun unsupportedSecurityIsRefusedWithoutJoining() {
        val phone = Phone { throw AssertionError("must not try to join") }
        start(phone)

        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.expect(WppMessageId.START_RESPONSE)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse(mode = WppSecurityMode.WPA2_ENTERPRISE))
        assertEquals(WppStatus.WIFI_INCORRECT_CREDENTIALS, status(hu.expect(WppMessageId.CONNECTION_STATUS)))
        awaitEnd()
        assertTrue(failure is WirelessBootstrapException)
    }

    @Test(timeout = 10_000)
    fun silentHeadUnitTimesOut() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(firstMessageTimeoutMs = 300, keepaliveIntervalMs = 0, frameGapMs = 0))
        awaitEnd()
        assertTrue(failure?.message.orEmpty(), failure?.message.orEmpty().contains("timed out after 300 ms waiting for the head unit's first message"))
        assertTrue((failure as WirelessBootstrapException).whileNegotiating)
    }

    @Test(timeout = 10_000)
    fun theFirstMessageEndsTheFirstMessageTimeout() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(
            firstMessageTimeoutMs = 300, messageTimeoutMs = 1_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0))
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        Thread.sleep(500) // past the first-message timeout, within the message timeout
        assertEquals(1L, finished.count)
        awaitEnd()
        assertTrue(failure?.message.orEmpty(), failure?.message.orEmpty().contains("timed out after 1000 ms waiting for a WifiStartRequest"))
    }

    @Test
    fun adaptersAreRecognisedByTheirBluetoothName() {
        assertTrue(WirelessBootstrap.isDongle("Intercooler-1234"))
        assertTrue(WirelessBootstrap.isDongle("AndroidAuto-5f2a"))
        assertFalse(WirelessBootstrap.isDongle("androidauto-5f2a"))
        assertFalse(WirelessBootstrap.isDongle("MY VW"))
        assertFalse(WirelessBootstrap.isDongle(null))
    }

    /** Some head units send no credentials before their start request is answered. */
    @Test(timeout = 10_000)
    fun theStartRequestIsAnsweredAtOnceAndTheInfoRequestRetried() {
        val phone = Phone { JoinResult.Joined() }
        start(phone, WirelessBootstrap.Options(messageTimeoutMs = 3_000, infoRetryMs = 200, keepaliveIntervalMs = 0, frameGapMs = 0))

        hu.send(WppMessageId.START_REQUEST, startRequest())
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        assertEquals("the first one \"lost\"", WppMessageId.INFO_REQUEST, hu.read().id)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        var frame = hu.read()
        while (frame.id == WppMessageId.INFO_REQUEST) frame = hu.read()
        assertEquals("answered once", WppMessageId.CONNECTION_STATUS, frame.id)
        assertNotNull(phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun infoRequestIsRepeatedUntilTheMessageTimeout() {
        start(Phone { throw AssertionError("must not try to join") },
            WirelessBootstrap.Options(messageTimeoutMs = 1_000, infoRetryMs = 200, keepaliveIntervalMs = 0, frameGapMs = 0))

        hu.send(WppMessageId.START_REQUEST, startRequest())
        val requests = LinkedBlockingQueue<WppFrame>()
        thread(name = "hu-reader", isDaemon = true) { runCatching { while (true) requests.put(hu.read()) } }
        awaitEnd()
        val e = failure as WirelessBootstrapException
        assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("timed out after 1000 ms waiting for a WifiInfoResponse"))
        assertTrue("the caller redials", e.whileNegotiating)
        // one request, then one every 200 ms until the 1 s timeout: more than the 3 a fixed count would allow
        assertTrue("${requests.size} requests", requests.count { it.id == WppMessageId.INFO_REQUEST } >= 4)
        assertEquals("the start request was answered once", 1, requests.count { it.id != WppMessageId.INFO_REQUEST })
    }

    @Test(timeout = 10_000)
    fun missingHeadUnitAddressFallsBackToTheGateway() {
        val phone = Phone { JoinResult.Joined(localAddress = "192.168.49.20", gateway = "192.168.49.1") }
        start(phone)

        hu.send(WppMessageId.START_REQUEST, startRequest(ip = ""))
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        assertEquals("192.168.49.1" to 5288, phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun headUnitHangingUpEarlyFails() {
        val phone = Phone { JoinResult.Joined() }
        start(phone)
        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.hangUp()
        awaitEnd()
        assertTrue((failure as WirelessBootstrapException).whileNegotiating)
        assertNull(phone.ready.poll())
    }

    @Test(timeout = 10_000)
    fun headUnitHangingUpWithoutAWordIsACarNotReady() {
        // The Mach-E right after the Bluetooth link comes up (#74): accepts RFCOMM, says nothing, hangs up.
        start(Phone { JoinResult.Joined() })
        hu.hangUp()
        awaitEnd()
        val e = failure as WirelessBootstrapException
        assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("before sending its WifiStartRequest"))
        assertTrue(e.whileNegotiating)
    }

    @Test(timeout = 10_000)
    fun closeCancelsAWaitingBootstrap() {
        val b = start(Phone { JoinResult.Joined() })
        Thread.sleep(100)
        b.close()
        awaitEnd()
        assertTrue(failure is WirelessBootstrapException)
        assertFalse("cancelling isn't retried", (failure as WirelessBootstrapException).whileNegotiating)
    }

    @Test(timeout = 10_000)
    fun versionResponseCarriesPhoneInfo() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0,
            instanceId = "phone-id-1", deviceName = "Pixel",
        ))

        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        val response = WifiVersionResponse.parseFrom(hu.expect(WppMessageId.VERSION_RESPONSE).payload)
        assertTrue("no phone_info", response.hasDeviceInfo())
        assertEquals("phone-id-1", response.deviceInfo.deviceId)
        assertEquals("Pixel", response.deviceInfo.deviceName)
        assertFalse("bluetooth_address is not sent", response.deviceInfo.hasBluetoothAddress())
    }

    @Test(timeout = 10_000)
    fun noPhoneInfoWithoutInstanceId() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0, deviceName = "Pixel",
        ))

        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        assertFalse(WifiVersionResponse.parseFrom(hu.expect(WppMessageId.VERSION_RESPONSE).payload).hasDeviceInfo())
    }

    @Test(timeout = 10_000)
    fun phonePingsAfterTheVersionExchange() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 100,
        ))

        // Google's receiver says nothing more and closes the link 10 s later unless the phone pings
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        val answeredAt = System.nanoTime()
        repeat(3) {
            val frame = hu.read()
            assertEquals("expected WifiPingRequest, got $frame", WppMessageId.PING_REQUEST, frame.id)
            assertTrue(WifiPingRequest.parseFrom(frame.payload).timestamp > 0)
        }
        val tookMs = (System.nanoTime() - answeredAt) / 1_000_000
        assertTrue("3 pings took $tookMs ms", tookMs < 1_000)
    }

    @Test(timeout = 10_000)
    fun pingsContinueThroughTheWholeFlow() {
        val phone = Phone { JoinResult.Joined() }
        start(phone, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 100,
        ))

        // the head unit starts by itself a moment after the version exchange; the phone pings meanwhile
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        hu.expect(WppMessageId.PING_REQUEST)
        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        assertEquals(WppStatus.SUCCESS, WifiStartResponse.parseFrom(hu.expect(WppMessageId.START_RESPONSE).payload).status.number)
        assertEquals(WppStatus.SUCCESS, status(hu.expect(WppMessageId.CONNECTION_STATUS)))
        assertEquals("10.0.0.1" to 5288, phone.ready.poll(2, TimeUnit.SECONDS))

        // and on while the link is held for the session
        repeat(2) { hu.expect(WppMessageId.PING_REQUEST) }
        hu.hangUp()
        awaitEnd()
        assertNull(failure)
    }

    @Test(timeout = 10_000)
    fun noPhonePingsWithoutVersionRequest() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 100,
        ))

        hu.send(WppMessageId.START_REQUEST, startRequest(ip = "192.168.4.1"))
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        // the info response is withheld, so nothing else is due
        val next = LinkedBlockingQueue<Result<WppFrame>>()
        thread(name = "hu-reader", isDaemon = true) { next.put(runCatching { hu.read() }) }
        assertNull("the phone sent something unprompted", next.poll(300, TimeUnit.MILLISECONDS))
    }

    /** Every ping there is, the link's and the join's, to a head unit of WPP [major].[minor]. */
    private fun pingsSent(major: Int, minor: Int, phonePings: Boolean? = null): Boolean {
        val joining = CountDownLatch(1)
        start(Phone { joining.countDown(); Thread.sleep(300); JoinResult.Joined() }, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 50, frameGapMs = 0, pingIntervalMs = 50, phonePings = phonePings,
        ))
        hu.send(WppMessageId.VERSION_REQUEST to WifiVersionRequest.newBuilder().setMajor(major).setMinor(minor).build(),
            WppMessageId.START_REQUEST to startRequest())
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        assertTrue(joining.await(2, TimeUnit.SECONDS))
        // one from the head unit is answered whatever the phone does by itself
        hu.send(WppMessageId.PING_REQUEST, WifiPingRequest.newBuilder().setTimestamp(7).build())
        val ids = mutableListOf<Int>()
        while (ids.lastOrNull() != WppMessageId.CONNECTION_STATUS) ids += hu.read().id
        assertTrue("its own ping wasn't answered", WppMessageId.PING_RESPONSE in ids)
        return WppMessageId.PING_REQUEST in ids
    }

    @Test(timeout = 10_000)
    fun aHeadUnitOfTheFirstVersionIsNotPinged() = assertFalse(pingsSent(1, 0))

    @Test(timeout = 10_000)
    fun theNextVersionIsPinged() = assertTrue(pingsSent(1, 1))

    @Test(timeout = 10_000)
    fun pingsCanBeForcedOnForTheFirstVersion() = assertTrue(pingsSent(1, 0, phonePings = true))

    @Test(timeout = 10_000)
    fun pingsCanBeTurnedOffForAnyVersion() = assertFalse(pingsSent(4, 2, phonePings = false))

    @Test
    fun onlyTheFirstVersionTakesNoPings() {
        assertFalse(WirelessBootstrap.takesPings(1 to 0))
        // no version request, or one without a version in it, says nothing: as for the others
        for (version in listOf(null, 0 to 0, 1 to 1, 1 to 7, 4 to 0, 4 to 2, 6 to 0)) assertTrue("$version", WirelessBootstrap.takesPings(version))
    }

    @Test(timeout = 10_000)
    fun repeatedVersionRequestKeepsOnePingStream() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 500,
        ))

        hu.send(WppMessageId.VERSION_REQUEST to versionRequest(), WppMessageId.VERSION_REQUEST to versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        hu.expect(WppMessageId.VERSION_RESPONSE)
        val first = WifiPingRequest.parseFrom(hu.expect(WppMessageId.PING_REQUEST).payload).timestamp
        val second = WifiPingRequest.parseFrom(hu.expect(WppMessageId.PING_REQUEST).payload).timestamp
        assertTrue("pings ${second - first} ms apart", second - first >= 250)
    }

    @Test(timeout = 10_000)
    fun noSecondPingStreamWhileJoining() {
        val phone = Phone { Thread.sleep(300); JoinResult.Joined() }
        start(phone, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 50, frameGapMs = 0, pingIntervalMs = 10_000,
        ))

        hu.send(WppMessageId.VERSION_REQUEST to versionRequest(), WppMessageId.START_REQUEST to startRequest())
        assertEquals(WppMessageId.VERSION_RESPONSE, hu.read().id)
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        // the join keepalive would ping every 50 ms here; the link pinger's first ping is not due yet
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        assertEquals(WppMessageId.CONNECTION_STATUS, hu.read().id)
    }

    /** The adapter order, with every ping setting on, to show none of them pings. */
    private fun adapterOptions() = WirelessBootstrap.Options(
        messageTimeoutMs = 3_000, keepaliveIntervalMs = 20, frameGapMs = 0, pingIntervalMs = 20,
        deviceSerial = "serial-1", instanceId = "phone-id-1", deviceName = "Pixel",
        handshake = WirelessHandshake.ADAPTER,
    )

    /** Whatever the phone sends next within [ms], or null. Its reader thread takes the frame after that, if any. */
    private fun nextFrameWithin(ms: Long): WppFrame? {
        val next = LinkedBlockingQueue<Result<WppFrame>>()
        thread(name = "hu-reader", isDaemon = true) { next.put(runCatching { hu.read() }) }
        return next.poll(ms, TimeUnit.MILLISECONDS)?.getOrNull()
    }

    @Test(timeout = 10_000)
    fun adapterOrderFollowsTheOfficialPhone() {
        val phone = Phone { Thread.sleep(200); JoinResult.Joined(localAddress = "192.168.4.2") }
        val b = start(phone, adapterOptions())

        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        // read(), not expect(): a ping anywhere in here would fail the test
        val version = hu.read()
        assertEquals(WppMessageId.VERSION_RESPONSE, version.id)
        val response = WifiVersionResponse.parseFrom(version.payload)
        assertEquals(6, response.major)
        assertEquals(1, response.minor)
        assertEquals(WppStatus.SUCCESS, response.status)
        assertFalse("status only: no serial", response.hasDeviceSerial())
        assertFalse("status only: no phone_info", response.hasDeviceInfo())
        assertFalse("status only: no channel type", response.hasSelectedWifiChannelType())

        hu.send(WppMessageId.START_REQUEST, startRequest(ip = "192.168.4.1"))
        val ack = hu.read()
        assertEquals("the start request is acknowledged first, got $ack", WppMessageId.START_RESPONSE, ack.id)
        val start = WifiStartResponse.parseFrom(ack.payload)
        assertEquals(WppStatus.SUCCESS, start.status.number)
        assertFalse(start.hasIpAddress())
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)

        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        // joining takes 200 ms with a 20 ms keepalive setting: still nothing but the status
        val joined = hu.read()
        assertEquals("only the connection status once joined, got $joined", WppMessageId.CONNECTION_STATUS, joined.id)
        assertEquals(WppStatus.SUCCESS, status(joined))
        assertEquals("192.168.4.1" to 5288, phone.ready.poll(2, TimeUnit.SECONDS))
        assertEquals(WirelessBootstrap.State.READY, b.state)

        // the head unit's pings are still answered, and the phone sends none of its own
        hu.send(WppMessageId.PING_REQUEST, WifiPingRequest.newBuilder().setTimestamp(7).build())
        assertEquals(WppMessageId.PING_RESPONSE, hu.read().id)
        // last: the reader thread it starts keeps the link's next frame
        assertNull("the phone sent something unprompted", nextFrameWithin(200))
    }

    @Test(timeout = 10_000)
    fun adapterOrderWithUnsolicitedCredentials() {
        val phone = Phone { JoinResult.Joined() }
        start(phone, adapterOptions())

        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        hu.send(WppMessageId.START_REQUEST, startRequest())
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        assertEquals("no info request: the credentials came already", WppMessageId.CONNECTION_STATUS, hu.read().id)
        assertEquals("10.0.0.1" to 5288, phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun adapterOrderReportsAMissingAddressInTheStatus() {
        start(Phone { JoinResult.Joined() }, adapterOptions())

        hu.send(WppMessageId.START_REQUEST, startRequest(ip = ""))
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        // no second start response contradicting the first one
        val connectionStatus = WifiConnectionStatus.parseFrom(hu.expect(WppMessageId.CONNECTION_STATUS).payload)
        assertEquals(WppStatus.INVALID_HOST, connectionStatus.status.number)
        assertFalse("no internal error text for the head unit", connectionStatus.hasErrorMessage())
        awaitEnd()
        assertEquals(WppStatus.INVALID_HOST, (failure as WirelessBootstrapException).status)
    }

    @Test(timeout = 10_000)
    fun adapterOrderFailureWhileNegotiatingCanBeRetried() {
        start(Phone { JoinResult.Joined() }, adapterOptions())

        // an adapter that dislikes the answer hangs up before sending its credentials
        hu.send(WppMessageId.START_REQUEST, startRequest())
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        // Read the info request first: hanging up while the phone is still sending it fails that
        // send instead, which says nothing about this test's case.
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)
        hu.hangUp()
        awaitEnd()
        assertTrue((failure as WirelessBootstrapException).whileNegotiating)
    }

    @Test(timeout = 10_000)
    fun startResponseStatusIsEncoded() {
        // Google's receiver reads a WifiStartResponse without status as a failure
        start(Phone { JoinResult.Joined(localAddress = "10.0.0.23") })

        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        val response = WifiStartResponse.parseFrom(hu.expect(WppMessageId.START_RESPONSE).payload)
        assertTrue(response.hasStatus())
        assertEquals(Status.STATUS_SUCCESS, response.status)
    }

    private fun phoneStartOptions(limitMs: Long = 50_000) = WirelessBootstrap.Options(
        messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0,
        phoneStartDelayMs = 100, phoneStartRetryMs = 100, phoneStartRetryLimitMs = limitMs,
    )

    private fun startResponse(status: Status, ip: String = "", port: Int = 0) = WifiStartResponse.newBuilder()
        .setStatus(status).apply { if (ip.isNotEmpty()) setIpAddress(ip).setPort(port) }.build()

    @Test(timeout = 10_000)
    fun phoneAsksAHeadUnitThatWaitsToStart() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23") }
        start(phone, phoneStartOptions())

        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        // sent empty
        assertEquals(0, hu.expect(WppMessageId.START_REQUEST).payload.size)
        hu.send(WppMessageId.START_RESPONSE, startResponse(Status.STATUS_SUCCESS, ip = "10.0.0.9", port = 5288))
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        // the head unit answered our request: no WifiStartResponse from us, only the join result
        assertEquals(WppStatus.SUCCESS, status(hu.read().also { assertEquals(WppMessageId.CONNECTION_STATUS, it.id) }))
        assertEquals("10.0.0.9" to 5288, phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun havalGetsAStartRequestOnTheFirstBluetoothLink() {
        val phone = Phone { JoinResult.Joined(localAddress = "10.0.0.23") }
        start(phone, WirelessBootstrap.Options(
            messageTimeoutMs = 4_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0,
        ))
        val version = versionRequest().toBuilder()
            .setCarInfo(WppCarInfo.newBuilder().setHeadUnitModel("GWMV3.5GWM202401Oversea"))
            .build()

        hu.send(WppMessageId.VERSION_REQUEST, version)
        hu.expect(WppMessageId.VERSION_RESPONSE)
        assertEquals(0, hu.expect(WppMessageId.START_REQUEST).payload.size)
        hu.send(WppMessageId.START_RESPONSE, startResponse(Status.STATUS_SUCCESS, ip = "10.0.0.1", port = 30515))
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        assertEquals(WppStatus.SUCCESS, status(hu.expect(WppMessageId.CONNECTION_STATUS)))
        assertEquals("10.0.0.1" to 30515, phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun phoneKeepsAskingWhileTheHeadUnitIsNotReadyThenStops() {
        start(Phone { JoinResult.Joined() }, phoneStartOptions(limitMs = 250))

        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        val frames = LinkedBlockingQueue<WppFrame>()
        thread(name = "hu-reader", isDaemon = true) { runCatching { while (true) frames.put(hu.read()) } }
        var requests = 0
        while (true) {
            val frame = frames.poll(600, TimeUnit.MILLISECONDS) ?: break
            assertEquals(WppMessageId.START_REQUEST, frame.id)
            requests++
            hu.send(WppMessageId.START_RESPONSE, startResponse(Status.STATUS_WIFI_NOT_YET_STARTED))
        }
        assertTrue("$requests start requests", requests in 2..5)
    }

    /** Answers every start request of ours with "not yet" until [untilMs], then with yes. Returns how long the phone stayed. */
    private fun notYetUntil(untilMs: Long, options: WirelessBootstrap.Options): Long {
        val since = System.nanoTime()
        fun passedMs() = (System.nanoTime() - since) / 1_000_000
        start(Phone { JoinResult.Joined() }, options)
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        runCatching {
            while (true) {
                if (hu.read().id != WppMessageId.START_REQUEST) continue
                hu.send(WppMessageId.START_RESPONSE, if (passedMs() < untilMs) startResponse(Status.STATUS_WIFI_NOT_YET_STARTED)
                    else startResponse(Status.STATUS_SUCCESS, ip = "10.0.0.9", port = 5288))
                if (passedMs() >= untilMs) break
            }
        }
        if (failure == null && passedMs() >= untilMs) return passedMs()
        awaitEnd()
        return passedMs()
    }

    @Test(timeout = 10_000)
    fun notYetKeepsTheLinkPastTheMessageTimeout() {
        notYetUntil(900, phoneStartOptions().copy(messageTimeoutMs = 300, phoneStartAnswerMs = 300))
        assertEquals("the head unit started at last", WppMessageId.INFO_REQUEST, hu.read().id)
    }

    @Test(timeout = 10_000)
    fun notYetEndsTheLinkAtItsLimit() {
        val tookMs = notYetUntil(5_000, phoneStartOptions(limitMs = 600).copy(messageTimeoutMs = 300))
        assertTrue("$tookMs ms", tookMs in 600..1_500)
        assertTrue((failure as WirelessBootstrapException).noStartRequest)
    }

    /** A car that a new link helps must get it as soon as if it had never been asked. */
    @Test(timeout = 10_000)
    fun onTheFirstDialNotYetEndsTheLinkAtTheMessageTimeout() {
        val tookMs = notYetUntil(5_000, phoneStartOptions().copy(messageTimeoutMs = 500, waitsOutNotYet = false))
        assertTrue("$tookMs ms", tookMs in 500..1_300)
        assertTrue("so the redial can wait it out", (failure as WirelessBootstrapException).noStartRequest)
    }

    @Test(timeout = 10_000)
    fun anUnansweredRequestEndsTheLinkEarly() {
        val since = System.nanoTime()
        start(Phone { JoinResult.Joined() }, phoneStartOptions().copy(messageTimeoutMs = 300, phoneStartAnswerMs = 400))
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        hu.expect(WppMessageId.START_REQUEST)
        awaitEnd()
        val tookMs = (System.nanoTime() - since) / 1_000_000
        assertTrue("$tookMs ms", tookMs in 450..1_300)
        assertTrue((failure as WirelessBootstrapException).noStartRequest)
    }

    /** The one head unit known to take longer than we wait says "not yet", and starts by itself right after (#232). */
    @Test(timeout = 10_000)
    fun aHeadUnitMayStartByItselfAfterNotYet() {
        val phone = Phone { JoinResult.Joined() }
        start(phone, phoneStartOptions().copy(waitsOutNotYet = false))
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        hu.expect(WppMessageId.START_REQUEST)
        hu.send(WppMessageId.START_RESPONSE to startResponse(Status.STATUS_WIFI_NOT_YET_STARTED), WppMessageId.START_REQUEST to startRequest())
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        assertEquals("not asked again", WppMessageId.CONNECTION_STATUS, hu.read().id)
        assertEquals("10.0.0.1" to 5288, phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun noPhoneStartRequestByDefault() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0, phoneStartRetryMs = 100))
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        val next = LinkedBlockingQueue<Result<WppFrame>>()
        thread(name = "hu-reader", isDaemon = true) { next.put(runCatching { hu.read() }) }
        assertNull("the phone asked to start on a first attempt", next.poll(400, TimeUnit.MILLISECONDS))
    }

    @Test(timeout = 10_000)
    fun headUnitThatWaitedForThePhoneIsFlaggedForTheRedial() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(messageTimeoutMs = 300, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0))
        hu.send(WppMessageId.VERSION_REQUEST, versionRequest())
        hu.expect(WppMessageId.VERSION_RESPONSE)
        awaitEnd()
        val e = failure as WirelessBootstrapException
        assertTrue(e.noStartRequest)
        assertTrue(e.whileNegotiating)
    }

    @Test(timeout = 10_000)
    fun silenceWithoutAVersionExchangeIsNotWaitingForThePhone() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(messageTimeoutMs = 300, infoRetryMs = 100, keepaliveIntervalMs = 0, frameGapMs = 0))
        // credentials but no version exchange: a later WifiStartRequest from us would not help
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        awaitEnd()
        assertFalse((failure as WirelessBootstrapException).noStartRequest)
    }

    @Test(timeout = 10_000)
    fun headUnitStartRequestCancelsOurs() {
        start(Phone { Thread.sleep(400); JoinResult.Joined() }, phoneStartOptions())
        hu.send(WppMessageId.VERSION_REQUEST to versionRequest(), WppMessageId.START_REQUEST to startRequest())
        assertEquals(WppMessageId.VERSION_RESPONSE, hu.read().id)
        assertEquals(WppMessageId.INFO_REQUEST, hu.read().id)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        // nothing in between while joining, past the 100 ms start-request delay
        assertEquals(WppMessageId.START_RESPONSE, hu.read().id)
        assertEquals(WppMessageId.CONNECTION_STATUS, hu.read().id)
    }

    @Test(timeout = 10_000)
    fun versionRequestWithoutMajorIsAnsweredWithOne() {
        start(Phone { JoinResult.Joined() })
        hu.send(WppMessageId.VERSION_REQUEST, WifiVersionRequest.getDefaultInstance())
        val response = WifiVersionResponse.parseFrom(hu.expect(WppMessageId.VERSION_RESPONSE).payload)
        assertEquals(1, response.major)
        assertEquals(0, response.minor)
        assertEquals(WppStatus.SUCCESS, response.status)
    }

    @Test(timeout = 10_000)
    fun unusualVersionIsStillAnsweredWithSuccess() {
        val phone = Phone { JoinResult.Joined() }
        start(phone)
        hu.send(WppMessageId.VERSION_REQUEST, WifiVersionRequest.newBuilder().setMajor(3).setMinor(0).build())
        val response = WifiVersionResponse.parseFrom(hu.expect(WppMessageId.VERSION_RESPONSE).payload)
        assertEquals(WppStatus.SUCCESS, response.status)
        assertEquals(3, response.major)

        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        hu.expect(WppMessageId.START_RESPONSE)
        assertNotNull(phone.ready.poll(2, TimeUnit.SECONDS))
    }

    @Test(timeout = 10_000)
    fun headUnitChannelsThePhoneCannotUseAreStillAnsweredWithSuccess() {
        start(Phone { JoinResult.Joined() }, WirelessBootstrap.Options(
            messageTimeoutMs = 3_000, keepaliveIntervalMs = 0, frameGapMs = 0, pingIntervalMs = 0,
            phoneWifiFrequencies = { setOf(2412, 2437, 2462) },
        ))
        hu.send(WppMessageId.VERSION_REQUEST, WifiVersionRequest.newBuilder().setMajor(4).setMinor(2)
            .addSupportedWifiChannels(5180).addSupportedWifiChannels(5745).build())
        val response = WifiVersionResponse.parseFrom(hu.expect(WppMessageId.VERSION_RESPONSE).payload)
        assertEquals(WppStatus.SUCCESS, response.status)
    }

    @Test
    fun stricterVersionStatusIsComputedForTheLog() {
        val any = listOf(2437)
        val phone = setOf(2437)
        assertEquals(WppStatus.SUCCESS, WirelessBootstrap.versionStatus(0, 0, emptyList(), phone))
        for (major in listOf(1, 4, 5, 6)) assertEquals("WPP $major", WppStatus.SUCCESS, WirelessBootstrap.versionStatus(major, 0, any, phone))
        for (major in listOf(2, 3, 7, 10, -1)) {
            assertEquals("WPP $major", WppStatus.NO_COMPATIBLE_VERSION, WirelessBootstrap.versionStatus(major, 0, any, phone))
        }
        // the channel check only applies below 4.5
        assertEquals(WppStatus.NO_SUPPORTED_WIFI_CHANNELS, WirelessBootstrap.versionStatus(4, 4, emptyList(), phone))
        assertEquals(WppStatus.SUCCESS, WirelessBootstrap.versionStatus(4, 5, emptyList(), phone))
        assertEquals(WppStatus.NO_SUPPORTED_WIFI_CHANNELS, WirelessBootstrap.versionStatus(1, 7, listOf(5180), phone))
    }

    @Test
    fun theSupportedBandsGiveTheirFrequencies() {
        val noFiveGHz = WirelessBootstrap.bandFrequencies(band24GHz = true, band5GHz = false, band6GHz = false)
        assertTrue(WirelessBootstrap.channelsUsable(listOf(2437), noFiveGHz))
        assertFalse(WirelessBootstrap.channelsUsable(listOf(5180, 5745), noFiveGHz))
        val dualBand = WirelessBootstrap.bandFrequencies(band24GHz = true, band5GHz = true, band6GHz = false)
        assertTrue(WirelessBootstrap.channelsUsable(listOf(5180), dualBand))
        assertTrue(WirelessBootstrap.channelsUsable(listOf(5825), dualBand))
        assertFalse(WirelessBootstrap.channelsUsable(listOf(5955), dualBand))
        assertTrue(WirelessBootstrap.channelsUsable(listOf(5955), WirelessBootstrap.bandFrequencies(false, false, true)))
    }

    @Test
    fun channelCheckRules() {
        val phone = setOf(2412, 5180)
        assertTrue(WirelessBootstrap.channelsUsable(listOf(5745, 5180), phone))
        assertFalse(WirelessBootstrap.channelsUsable(listOf(5745), phone))
        assertFalse("no channels listed", WirelessBootstrap.channelsUsable(emptyList(), phone))
        assertTrue("channel numbers are not checked", WirelessBootstrap.channelsUsable(listOf(36), phone))
        assertTrue("5000 is not checked", WirelessBootstrap.channelsUsable(listOf(5000), phone))
        assertTrue("unknown phone frequencies skip the check", WirelessBootstrap.channelsUsable(emptyList(), null))
    }

    @Test
    fun securityModesMapToWhatThePhoneCanConfigure() {
        assertEquals(WifiSecurity.WPA2_PERSONAL, WppSecurityMode.toSecurity(8, "pw"))
        assertEquals(WifiSecurity.WPA3_PERSONAL, WppSecurityMode.toSecurity(32, "pw"))
        assertEquals(WifiSecurity.WPA2_WPA3_PERSONAL, WppSecurityMode.toSecurity(40, "pw"))
        assertEquals(WifiSecurity.OPEN, WppSecurityMode.toSecurity(1, ""))
        // aasdk's in-session numbering and an unset field
        assertEquals(WifiSecurity.WPA2_PERSONAL, WppSecurityMode.toSecurity(5, "pw"))
        assertEquals(WifiSecurity.WPA2_PERSONAL, WppSecurityMode.toSecurity(0, "pw"))
        assertEquals(WifiSecurity.UNSUPPORTED, WppSecurityMode.toSecurity(2, "pw"))
        assertEquals(WifiSecurity.UNSUPPORTED, WppSecurityMode.toSecurity(24, "pw"))
    }

    @Test
    fun framingMatchesTheWireFormat() {
        val bytes = encodeWppFrame(WppMessageId.START_RESPONSE, byteArrayOf(0x18, 0x00))
        assertArrayEquals(byteArrayOf(0, 2, 0, 7, 0x18, 0), bytes)
        val frame = readWppFrame(bytes.inputStream())!!
        assertEquals(WppMessageId.START_RESPONSE, frame.id)
        assertArrayEquals(byteArrayOf(0x18, 0), frame.payload)
        assertNull(readWppFrame(ByteArray(0).inputStream()))
    }

    @Test
    fun payloadsOver1024BytesAreStillRead() {
        val frame = readWppFrame(encodeWppFrame(WppMessageId.INFO_RESPONSE, ByteArray(5000)).inputStream())!!
        assertEquals(5000, frame.payload.size)
        val e = runCatching { encodeWppFrame(WppMessageId.INFO_RESPONSE, ByteArray(0x10000)) }.exceptionOrNull()
        assertTrue("expected the 64 KiB encode limit, got $e", e is IllegalArgumentException)
    }

    @Test(timeout = 10_000)
    fun oversizedFrameIsOnlyLogged() {
        val phone = Phone { JoinResult.Joined() }
        start(phone)
        hu.send(WppMessageId.START_REQUEST, startRequest())
        hu.expect(WppMessageId.INFO_REQUEST)
        huToPhone.output.write(encodeWppFrame(99, ByteArray(2000)))
        hu.send(WppMessageId.INFO_RESPONSE, infoResponse())
        hu.expect(WppMessageId.START_RESPONSE)
        assertNotNull(phone.ready.poll(2, TimeUnit.SECONDS))
    }
}
