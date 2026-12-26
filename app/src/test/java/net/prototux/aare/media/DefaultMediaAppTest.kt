package net.prototux.aare.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultMediaAppTest {
    @Test
    fun picksTheFirstInstalledInPriorityOrder() {
        assertEquals("com.pandora.android", pickDefaultMediaApp(listOf("com.pandora.android", "com.amazon.mp3")))
        assertEquals("com.spotify.music", pickDefaultMediaApp(listOf("com.amazon.mp3", "com.spotify.music")))
    }

    @Test
    fun startsWithWhatPlaysThenTheLastPick() {
        val installed = listOf("com.google.android.apps.youtube.music", "ua.radio")
        assertEquals("ua.radio", startingMediaApp(installed, playing = "ua.radio", picked = "com.google.android.apps.youtube.music"))
        assertEquals("ua.radio", startingMediaApp(installed, playing = null, picked = "ua.radio"))
        assertEquals("com.google.android.apps.youtube.music", startingMediaApp(installed, playing = null, picked = null))
    }

    /** A paused video of an app that isn't a media app here must not take the bar's music button. */
    @Test
    fun anAppTheCarCantOpenDoesNotCount() {
        val installed = listOf("com.google.android.apps.youtube.music", "ua.radio")
        assertEquals("ua.radio", startingMediaApp(installed, playing = "com.google.android.youtube", picked = "ua.radio"))
        assertEquals("com.google.android.apps.youtube.music", startingMediaApp(installed, playing = "com.google.android.youtube", picked = null))
        assertNull(startingMediaApp(installed, playing = null, picked = "com.gone"))
    }

    @Test
    fun nullWhenNoneOfTheDefaultsAreInstalled() {
        assertNull(pickDefaultMediaApp(listOf("com.example.other")))
        assertNull(pickDefaultMediaApp(emptyList()))
    }
}
