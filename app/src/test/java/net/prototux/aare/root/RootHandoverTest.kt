package net.prototux.aare.root

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import java.util.concurrent.TimeUnit
import org.junit.Test

/** The one-time token that tells a root helper's broadcast from any other app's. */
class RootHandoverTest {
    @Test fun eachStartGetsItsOwnLongToken() {
        val a = RootHandover.newToken()
        assertEquals(64, a.length)
        assertTrue(a.all { it in '0'..'9' || it in 'a'..'f' })
        assertNotEquals(a, RootHandover.newToken())
    }

    @Test fun onlyTheExactTokenOpensIt() {
        val t = RootHandover.newToken()
        assertTrue(RootHandover.matches(t, t))
        assertFalse(RootHandover.matches(t, null))
        assertFalse(RootHandover.matches(t, ""))
        assertFalse(RootHandover.matches(t, t.dropLast(1)))
        assertFalse(RootHandover.matches(t, RootHandover.newToken()))
    }

    @Test fun suSayingNoIsARefusal() {
        // A root manager's denial: EACCES, with or without saying it.
        assertTrue(RootHandover.suRefused(13, ""))
        assertTrue(RootHandover.suRefused(13, "Permission denied"))
        assertTrue(RootHandover.suRefused(1, "Permission denied\n"))
        assertTrue(RootHandover.suRefused(1, "su: permission denied"))
    }

    @Test fun aHelperFailingIsNotARefusal() {
        assertFalse(RootHandover.suRefused(1, ""))
        assertFalse(RootHandover.suRefused(0, ""))
        assertFalse(RootHandover.suRefused(1, "java.lang.SecurityException: Permission Denial: not allowed\n\tat android.os.Parcel"))
        assertFalse(RootHandover.suRefused(137, "could not act as the shell app: Permission denied somewhere"))
    }

    /** What a POSIX shell makes of [line]: each word it ends up with, as the host's sh splits it. */
    private fun words(line: String): List<String> {
        val p = ProcessBuilder("sh", "-c", "for w in $line; do printf '%s\\0' \"\$w\"; done").redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(5, TimeUnit.SECONDS))
        assertEquals(out, 0, p.exitValue())
        return out.split('\u0000').dropLast(1)
    }

    @Test fun anyArgumentReachesTheShellAsOneWord() {
        val hostile = listOf(
            "net.prototux.aare", "", "a b", "it's", "'", "''", "'\\''", "\"quoted\"", "\$HOME", "\$(echo pwned)",
            "`id`", "a; id", "a && id", "a | id", "a\nid", "*", "~", "\\", "a#b", "--user 0", "x'; id; echo '",
        )
        for (s in hostile) assertEquals(s, listOf(s), words(RootHandover.quote(s)))
        assertEquals(hostile, words(hostile.joinToString(" ") { RootHandover.quote(it) }))
    }

    @Test fun theCommandQuotesEveryPart() {
        assertEquals(
            "CLASSPATH='/data/app/~~x/base.apk' app_process / 'net.prototux.aare.launch.LaunchMain' 'net.prototux.aare' 'a'\\''b'",
            RootHandover.command("/data/app/~~x/base.apk", "net.prototux.aare.launch.LaunchMain", listOf("net.prototux.aare", "a'b")),
        )
    }
}
