package net.prototux.aare.ui.home

import net.prototux.aare.permissions.SetupChecklist.Item
import net.prototux.aare.permissions.SetupChecklist.Row
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.HeadUnitKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStateTest {
    private fun rows(permissions: Boolean, notifications: Boolean, audio: Boolean, shizuku: Boolean = false) =
        (if (shizuku) listOf(Row(Item.SHIZUKU_GRANT, false)) else emptyList()) +
            listOf(Row(Item.PERMISSIONS, permissions), Row(Item.NOTIFICATION_ACCESS, notifications), Row(Item.AUDIO, audio))

    @Test fun `a new phone is asked for one thing at a time`() {
        assertEquals(HomeState.SetUp(Item.PERMISSIONS, 1, 3), homeState(false, 0, rows(false, false, false)))
        assertEquals(HomeState.SetUp(Item.NOTIFICATION_ACCESS, 2, 3), homeState(false, 0, rows(true, false, false)))
        assertEquals(HomeState.SetUp(Item.AUDIO, 3, 3), homeState(false, 0, rows(true, true, false)))
    }

    @Test fun `the Shizuku shortcut is no step`() {
        assertEquals(HomeState.SetUp(Item.PERMISSIONS, 1, 3), homeState(false, 0, rows(false, false, false, shizuku = true)))
    }

    @Test fun `with a known car the same is something to fix`() {
        assertEquals(HomeState.Fix(Item.AUDIO), homeState(false, 2, rows(true, true, false)))
    }

    @Test fun `all allowed waits for a car`() {
        assertEquals(HomeState.Ready(0), homeState(false, 0, emptyList()))
        assertEquals(HomeState.Ready(3), homeState(false, 3, emptyList()))
    }

    @Test fun `in the car only missing sound is said`() {
        assertEquals(HomeState.InCar(noSound = false), homeState(true, 1, emptyList()))
        assertEquals(HomeState.InCar(noSound = false), homeState(true, 1, rows(true, false, true)))
        assertEquals(HomeState.InCar(noSound = true), homeState(true, 1, rows(true, true, false)))
    }

    private fun withCertificate(certificate: Boolean, permissions: Boolean) =
        listOf(Row(Item.CERTIFICATE, certificate)) + rows(permissions, false, false)

    @Test fun `the certificate is the first step of a new phone`() {
        assertEquals(HomeState.SetUp(Item.CERTIFICATE, 1, 4), homeState(false, 0, withCertificate(certificate = false, permissions = false)))
        assertEquals(HomeState.SetUp(Item.PERMISSIONS, 2, 4), homeState(false, 0, withCertificate(certificate = true, permissions = false)))
        // Still asked when what Android grants is mostly there already.
        assertEquals(HomeState.SetUp(Item.CERTIFICATE, 3, 4), homeState(false, 0, listOf(Row(Item.CERTIFICATE, false)) + rows(true, true, false)))
    }

    @Test fun `with a known car the certificate step isn't brought up`() {
        assertEquals(HomeState.Fix(Item.PERMISSIONS), homeState(false, 1, withCertificate(certificate = false, permissions = false)))
        val allAllowed = listOf(Row(Item.CERTIFICATE, false)) + rows(true, true, true)
        assertEquals(HomeState.Ready(2), homeState(false, 2, allAllowed))
    }

    private val store = DashLayoutStore()
        .rememberHeadUnit(HeadUnitKey("Golf", 800, 480))
        .rememberHeadUnit(HeadUnitKey("Yaris", 1280, 720))
        .rememberHeadUnit(HeadUnitKey("Golf", 1066, 600))

    @Test fun `the car driven last comes first, each once with its newest screen`() {
        assertEquals(
            listOf(HomeCar("Yaris", HeadUnitKey("Yaris", 1280, 720)), HomeCar("Golf", HeadUnitKey("Golf", 1066, 600))),
            homeCars(mapOf("Golf" to 100L, "Yaris" to 200L), store),
        )
    }

    @Test fun `a car without a known screen is there too`() {
        assertEquals(HomeCar("XC40", null), homeCars(mapOf("XC40" to 300L, "Golf" to 100L), store).first())
        assertEquals(emptyList<HomeCar>(), homeCars(emptyMap(), DashLayoutStore()))
    }

    @Test fun `a forgotten car doesn't come back from its screen`() {
        assertEquals(listOf("Golf"), homeCars(mapOf("Golf" to 100L), store).map { it.name })
        assertEquals(emptyList<HomeCar>(), homeCars(emptyMap(), store))
    }

    @Test fun `the connected car is found by its name`() {
        val cars = homeCars(mapOf("Golf" to 100L), store)
        assertEquals(cars.first { it.name == "Golf" }, connectedCar(" golf ", cars))
        assertEquals(HomeCar("Clio", null), connectedCar("Clio", cars))
    }

    @Test fun `cable or wireless`() {
        assertTrue(isCable("usb Android Android Auto 1.0"))
        assertTrue(isCable("adb"))
        assertFalse(isCable("tcp /192.168.1.2:5277"))
        assertFalse(isCable("CarPlay over Wi-Fi"))
    }

    @Test fun `cars take turns until one is picked`() {
        var last = -1
        val turns = CarTurns(0, 3) { last = it }
        turns.next(); turns.next(); turns.next()
        assertEquals(0, turns.shown)
        assertTrue(turns.auto)
        turns.pick(2)
        assertEquals(2, turns.shown)
        assertEquals(2, last)
        assertFalse(turns.auto)
        turns.pick(3)
        assertEquals(2, turns.shown)
    }
}
