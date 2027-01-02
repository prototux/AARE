package net.prototux.aare.ui

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingTextTest {
    private val rest = "On: the video's SPS/PPS goes out only at the start. Off: before every key frame, as usual."

    @Test fun `a long text starts with its first sentence`() =
        assertEquals("Try On when the car plays the sound but shows no picture.", leadOf("Try On when the car plays the sound but shows no picture. $rest", Locale.ENGLISH))

    @Test fun `a short text shows whole`() = assertNull(leadOf("A banner on the car screen for each new message. Shown while driving too.", Locale.ENGLISH))

    @Test fun `a first sentence that says nothing takes the next one along`() =
        assertEquals("Off by default. Lets http:// addresses on your home network work.",
            leadOf("Off by default. Lets http:// addresses on your home network work. Not encrypted: anyone on that network can read the requests.", Locale.ENGLISH))

    @Test fun `one long sentence isn't cut`() =
        assertNull(leadOf("Screen capture copies the sound, so the phone would keep playing too: its media volume goes to 0 while connected and comes back after", Locale.ENGLISH))

    @Test fun `nor are a few last words hidden`() =
        assertNull(leadOf("A button on the album art shows it on the whole car screen, in stereo, for as long as the music plays there. Uses more battery.", Locale.ENGLISH))

    @Test fun `sentences of other languages are found too`() {
        assertEquals("音楽やビデオは、スマートフォンのアプリが録音しているあいだ一時停止し、終わると自動で再生を続けます。",
            leadOf("音楽やビデオは、スマートフォンのアプリが録音しているあいだ一時停止し、終わると自動で再生を続けます。" + "次の接続から有効になります。車のマイクを使うアプリや音声メッセージ、音声アシスタントにも同じように働きます。".repeat(2), Locale.JAPANESE))
    }
}
