package net.prototux.aare.aap.link

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.control.message.DriverPositionOuterClass.DriverPosition
import aap_protobuf.service.control.message.HeadUnitInfoOuterClass.HeadUnitInfo
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import aap_protobuf.service.media.sink.message.DisplayTypeOuterClass.DisplayType
import net.prototux.aare.aap.AapSession
import net.prototux.aare.link.LinkStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is opened of the services a car lists, and who gets it. */
class AapLinkTest {
    private val phone = FakePhone()

    private fun opened(vararg services: Service, rules: AapRules = AapRules()): List<Int> = phone.link(rules).discover(car(*services)).map { it.id }

    private fun car(vararg services: Service) = ServiceDiscoveryResponse.newBuilder().addAllChannels(services.toList()).build()

    @Test
    fun everythingAarePlaysAPartInIsOpenedInTheCarsOrder() {
        val ids = opened(sensors(9), screen(1), speaker(2), speaker(3, AudioStreamType.AUDIO_STREAM_GUIDANCE), input(4, touch = true), mic(5),
            route(6), playback(7), phoneStatus(8), bluetooth(10), wifi(11))
        // The input service comes last: which one it is depends on the main screen's.
        assertEquals(listOf(9, 1, 2, 3, 5, 6, 7, 8, 10, 11, 4), ids)
        val offer = phone.offer!!
        assertEquals(2, offer.speakers.size)
        assertTrue(offer.touch)
        listOf(offer.screen, offer.microphone, offer.controls, offer.route, offer.media, offer.phone, offer.bluetooth).forEach { assertNotNull(it) }
        assertNull(offer.cluster)
        assertFalse(phone.notes.any { it.startsWith("not opening") })
    }

    @Test
    fun aCarWithNothingOffersNothing() {
        assertEquals(emptyList<Int>(), opened())
        assertNull(phone.offer!!.screen)
        assertFalse(phone.offer!!.touch)
    }

    @Test
    fun theClustersScreenIsAskedForOnlyInACarThatHasOne() {
        opened(screen(1))
        assertEquals(0, phone.clustersAsked)
        assertEquals(listOf(1, 2), opened(screen(1), screen(2, DisplayType.DISPLAY_TYPE_CLUSTER), screen(3, DisplayType.DISPLAY_TYPE_AUXILIARY)))
        assertEquals(1, phone.clustersAsked)
        assertEquals("not opening: video#3", phone.notes.last())
    }

    @Test
    fun theInputServiceIsTheMainScreens() {
        assertEquals(listOf(1, 5), opened(screen(1, display = 7), input(4, display = 2, touch = true), input(5, display = 7, touch = true)))
        // Its own has no panel: the one that has.
        assertEquals(listOf(1, 4), opened(screen(1, display = 7), input(5, display = 7), input(4, display = 2, touch = true)))
        // None has: a car with only a knob.
        assertEquals(listOf(1, 5), opened(screen(1), input(5), input(4)))
        assertFalse(phone.offer!!.touch)
    }

    @Test
    fun soundThatGoesElsewhereLeavesTheSpeakersClosed() {
        assertEquals(listOf(1, 5), opened(screen(1), speaker(2), mic(5), rules = AapRules(speakers = false)))
        assertEquals(emptyList<Any>(), phone.offer!!.speakers)
        assertTrue("sound output: not opening audio:AUDIO_STREAM_MEDIA#2" in phone.notes)
    }

    @Test
    fun callsAndAnEncodedTwinStayClosed() {
        assertEquals(listOf(3), opened(speaker(1, AudioStreamType.AUDIO_STREAM_TELEPHONY),
            speaker(2, codec = MediaCodecType.MEDIA_CODEC_AUDIO_AAC_LC), speaker(3)))
        // Alone, the encoded one is better than no sound.
        assertEquals(listOf(2), opened(speaker(2, codec = MediaCodecType.MEDIA_CODEC_AUDIO_AAC_LC)))
    }

    @Test
    fun aCarsRules() {
        val rules = AapRules(skips = { it == "mic" || it == "radio" }, opens = { it == "vendor" || it == "radio" })
        assertEquals(listOf(1, 6), opened(mic(5), vendor(6), radio(7), screen(1), rules = rules).sorted())
        assertTrue("vehicles.json: opening vendor#6" in phone.notes)
        assertTrue("vehicles.json: not opening mic#5" in phone.notes)
    }

    @Test
    fun whoTheCarIs() {
        val response = ServiceDiscoveryResponse.newBuilder().setMake("Old make").setDisplayName("My car")
            .setDriverPosition(DriverPosition.DRIVER_POSITION_RIGHT).addChannels(bluetooth(3))
            .setHeadunitInfo(HeadUnitInfo.newBuilder().setModel("Fiesta").setHeadUnitMake("Maker"))
        phone.link().discover(response.build())
        val car = phone.car!!
        // The older fields fill in for what the newer block leaves out.
        assertEquals("Old make Fiesta Maker", car.identity.name)
        assertEquals("Old make", car.identity.make)
        assertEquals("My car", car.displayName)
        assertEquals("aa:bb:cc:dd:ee:ff", car.bluetoothAddress)
        assertTrue(car.rightHandDrive)
        assertNull(car.identity.protocol)
    }

    @Test
    fun aCarWithoutANameGoesByItsDisplayName() {
        phone.link().discover(ServiceDiscoveryResponse.newBuilder().setDisplayName("My car").build())
        assertEquals("My car", phone.car!!.identity.name)
        assertNull(phone.car!!.bluetoothAddress)
    }

    @Test
    fun theStagesOfAConnection() {
        assertEquals(listOf(LinkStage.ANSWERING, LinkStage.SECURING, LinkStage.SECURING, LinkStage.INTRODUCING, LinkStage.OPENING, LinkStage.RUNNING, LinkStage.ENDED),
            AapSession.State.entries.map { it.toLinkStage() })
        assertEquals(LinkStage.ANSWERING, phone.link().stage)
    }
}
