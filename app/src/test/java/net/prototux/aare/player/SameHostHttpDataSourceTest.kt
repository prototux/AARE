package net.prototux.aare.player

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

/** Playback follows a redirect only on the same server, so the sign-in header never leaves it. */
class SameHostHttpDataSourceTest {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
    private val seen = CopyOnWriteArrayList<String>()
    private val port get() = server.address.port
    private val loopback: (String) -> Array<InetAddress> = { arrayOf(InetAddress.getLoopbackAddress()) }

    init {
        server.createContext("/") { ex ->
            seen += "${ex.requestURI.path} token=${ex.requestHeaders.getFirst("Authorization")} range=${ex.requestHeaders.getFirst("Range")}"
            when (ex.requestURI.path) {
                "/same" -> { ex.responseHeaders.add("Location", "/video"); ex.sendResponseHeaders(302, -1) }
                "/other" -> { ex.responseHeaders.add("Location", "http://localhost:$port/video"); ex.sendResponseHeaders(302, -1) }
                else -> { val body = "picture".toByteArray(); ex.sendResponseHeaders(200, body.size.toLong()); ex.responseBody.write(body) }
            }
            ex.close()
        }
        server.start()
    }

    @After fun stop() = server.stop(0)

    private val auth = mapOf("Authorization" to "MediaBrowser Token=\"secret\"")

    @Test fun followsARedirectOnTheSameServer() {
        val (c, at) = SameHostHttpDataSource.connect(URL("http://127.0.0.1:$port/same"), auth, "bytes=5-", true, loopback)
        assertEquals(200, c.responseCode)
        assertEquals("/video", at.path)
        c.disconnect()
        assertEquals(listOf("/same token=MediaBrowser Token=\"secret\" range=bytes=5-", "/video token=MediaBrowser Token=\"secret\" range=bytes=5-"), seen)
    }

    @Test fun refusesARedirectToAnotherHost() {
        try {
            SameHostHttpDataSource.connect(URL("http://127.0.0.1:$port/other"), auth, null, true, loopback)
            fail("followed a redirect to another host")
        } catch (_: SameHostHttpDataSource.RedirectRefused) {
        }
        assertEquals("the other host was never asked", 1, seen.size)
    }

    @Test fun rangeHeader() {
        assertNull(SameHostHttpDataSource.range(0, -1))
        assertEquals("bytes=100-", SameHostHttpDataSource.range(100, -1))
        assertEquals("bytes=100-199", SameHostHttpDataSource.range(100, 100))
    }
}
