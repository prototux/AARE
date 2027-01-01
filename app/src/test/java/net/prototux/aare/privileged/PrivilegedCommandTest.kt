package net.prototux.aare.privileged

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fixed commands the privileged helpers run: their exact argv, and how their result is read. */
class PrivilegedCommandTest {
    @Test fun locationSwitch() {
        assertEquals(listOf("cmd", "location", "set-location-enabled", "true"), PrivilegedCommand.LocationEnabled(true).argv)
        assertEquals(listOf("cmd", "location", "set-location-enabled", "false"), PrivilegedCommand.LocationEnabled(false).argv)
    }

    @Test fun wakeup() {
        assertEquals(listOf("/system/bin/cmd", "power", "wakeup"), PrivilegedCommand.Wakeup.argv)
        assertEquals(listOf("dumpsys", "SurfaceFlinger", "--events"), PrivilegedCommand.DrawSignals.argv)
    }

    @Test fun locationBridge() {
        assertEquals(
            listOf("am", "start-foreground-service", "-n", "net.prototux.aare/net.prototux.aare.service.LocationBridgeService"),
            PrivilegedCommand.StartLocationBridge("net.prototux.aare").argv,
        )
    }

    @Test fun theBridgeClassIsTheService() {
        assertEquals(net.prototux.aare.service.LocationBridgeService::class.java.name, PrivilegedCommand.BRIDGE_CLASS)
    }

    @Test fun voiceSession() {
        assertEquals(listOf("cmd", "settings", "get", "secure", "voice_interaction_service"), PrivilegedCommand.ActiveVoiceService.argv)
        assertEquals(listOf("cmd", "voiceinteraction", "show"), PrivilegedCommand.ShowVoiceSession.argv)
        assertEquals(listOf("cmd", "voiceinteraction", "hide"), PrivilegedCommand.HideVoiceSession.argv)
        assertEquals(
            listOf("am", "start", "-a", "android.intent.action.VOICE_COMMAND", "-p", "com.example.voice", "-f", "0x10000000", "--display", "0"),
            PrivilegedCommand.VoiceCommand("com.example.voice").argv,
        )
        // An assistant that answers the assist intent only.
        assertEquals("android.intent.action.ASSIST", PrivilegedCommand.VoiceCommand("com.example.voice", assist = true).argv[3])
    }

    @Test fun aPackageIsOneArgumentWhateverItHolds() {
        // The helper refuses such a name first (HelperInput); even so it could never become more arguments.
        val argv = PrivilegedCommand.VoiceCommand("x; reboot -n").argv
        assertEquals(10, argv.size)
        assertEquals("x; reboot -n", argv[5])
    }

    @Test fun everyCommandHasATimeout() {
        val all = listOf(PrivilegedCommand.LocationEnabled(true), PrivilegedCommand.Wakeup, PrivilegedCommand.DrawSignals, PrivilegedCommand.StartLocationBridge("a.b"),
            PrivilegedCommand.ActiveVoiceService, PrivilegedCommand.ShowVoiceSession, PrivilegedCommand.HideVoiceSession,
            PrivilegedCommand.VoiceCommand("a.b"))
        for (c in all) assertTrue(c.argv.toString(), c.timeoutMs in 1..15_000)
    }

    @Test fun amReportsErrorsOnItsOutput() {
        val bridge = PrivilegedCommand.StartLocationBridge("a.b")
        assertTrue(bridge.succeeded(FixedRun(0, "Starting service: Intent { cmp=a.b/.X }")))
        assertFalse(bridge.succeeded(FixedRun(0, "Error: Not found; no service started.")))
        assertFalse(bridge.succeeded(FixedRun(255, "")))
        assertFalse(bridge.succeeded(FixedRun(null, "", timedOut = true)))
        val voice = PrivilegedCommand.VoiceCommand("a.b")
        assertTrue(voice.succeeded(FixedRun(0, "Starting: Intent { act=android.intent.action.VOICE_COMMAND }")))
        assertFalse(voice.succeeded(FixedRun(0, "Error: Activity not started, unable to resolve Intent")))
    }

    @Test fun showReportsFailuresOnItsOutput() {
        val show = PrivilegedCommand.ShowVoiceSession
        assertTrue(show.succeeded(FixedRun(0, "")))
        assertFalse(show.succeeded(FixedRun(0, "callback failed")))
        assertFalse(show.succeeded(FixedRun(0, "showSessionForActiveService() returned false")))
        assertFalse(show.succeeded(FixedRun(255, "")))
        assertFalse(PrivilegedCommand.HideVoiceSession.succeeded(FixedRun(0, "hideSessionFromSession() failed")))
        assertTrue(PrivilegedCommand.HideVoiceSession.succeeded(FixedRun(0, "")))
    }

    @Test fun activeVoicePackage() {
        assertEquals("com.google.android.googlequicksearchbox",
            PrivilegedCommand.voicePackage("com.google.android.googlequicksearchbox/com.google.android.voiceinteraction.GsaVoiceInteractionService\n"))
        assertEquals("org.example.voice", PrivilegedCommand.voicePackage("org.example.voice/.Service"))
        assertNull(PrivilegedCommand.voicePackage("null"))
        assertNull(PrivilegedCommand.voicePackage(""))
        assertNull(PrivilegedCommand.voicePackage("not a package/x"))
    }
}
