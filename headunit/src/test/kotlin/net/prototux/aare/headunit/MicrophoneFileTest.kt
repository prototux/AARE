package net.prototux.aare.headunit

import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicrophoneFileTest {
    @Test fun aSoundFileIsTheMicrophoneWithSilenceAfterIt() {
        // One and a half chunks of 20 ms.
        val sound = ByteArray(960) { (it % 100 + 1).toByte() }
        val file = File.createTempFile("mic", ".wav").apply { deleteOnExit() }
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(sound), AudioFormat(16_000f, 16, 1, true, false), 480), AudioFileFormat.Type.WAVE, file)
        val chunks = LinkedBlockingQueue<ByteArray>()
        val mic = Microphone(file) { b, n -> chunks.add(b.copyOf(n)) }
        assertTrue(mic.open())
        val got = List(3) { chunks.poll(5, TimeUnit.SECONDS)!! }
        mic.close()
        assertArrayEquals(sound + ByteArray(960), got.reduce(ByteArray::plus))
    }

    @Test fun aFileThatIsNoSoundIsRefused() {
        val file = File.createTempFile("mic", ".wav").apply { deleteOnExit(); writeText("no sound") }
        assertFalse(Microphone(file) { _, _ -> }.open())
    }
}
