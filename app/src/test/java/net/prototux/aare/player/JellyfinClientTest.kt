package net.prototux.aare.player

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class JellyfinClientTest {
    private class Recorded(val method: String, val url: String, val headers: Map<String, String>, val body: String?)

    /** Answers by URL prefix, recording each request. */
    private class FakeHttp(private val answers: List<Pair<String, Pair<Int, String>>>) : JellyfinHttp {
        val requests = ArrayList<Recorded>()
        override fun request(method: String, url: String, headers: Map<String, String>, body: String?): Pair<Int, ByteArray> {
            requests += Recorded(method, url, headers, body)
            val (code, text) = answers.firstOrNull { url.startsWith(it.first) }?.second ?: (404 to "")
            return code to text.toByteArray()
        }
    }

    private val account = JellyfinAccount("https://jf.example:8096", "user1", "Jeff", "tok123", "dev9")

    @Test fun signInDefaultsToHttpsPostsCredentialsAndKeepsTheToken() {
        val http = FakeHttp(listOf("https://jf.example:8096/Users/AuthenticateByName" to (200 to
            """{"AccessToken":"tok123","ServerId":"s1","User":{"Id":"user1","Name":"Jeff"}}""")))
        val a = JellyfinClient.signIn(" jf.example:8096/ ", "jeff", "secret", "dev9", http = http)
        assertEquals(JellyfinAccount("https://jf.example:8096", "user1", "Jeff", "tok123", "dev9", allowLanHttp = false), a)
        val r = http.requests.single()
        assertEquals("POST", r.method)
        val body = JSONObject(r.body!!)
        assertEquals("jeff", body.getString("Username")); assertEquals("secret", body.getString("Pw"))
        val auth = r.headers.getValue("Authorization")
        assertTrue(auth.startsWith("MediaBrowser Client=\"AARE\""))
        assertTrue(auth.contains("DeviceId=\"dev9\""))
        assertFalse(auth.contains("Token=")) // none yet
    }

    @Test fun wrongPasswordSaysSoWithoutLeakingIt() {
        val http = FakeHttp(listOf("https://jf.example:8096/Users/AuthenticateByName" to (401 to "")))
        try {
            JellyfinClient.signIn("https://jf.example:8096", "jeff", "secret", "dev9", http = http)
            fail()
        } catch (e: JellyfinException) {
            assertEquals("Wrong username or password", e.message)
            assertFalse(e.message!!.contains("secret"))
        }
    }

    @Test fun unreachableServerIsAJellyfinError() {
        val http = JellyfinHttp { _, _, _, _ -> throw IOException("refused") }
        try {
            JellyfinClient.signIn("https://jf.example", "u", "p", "d", http = http)
            fail()
        } catch (e: JellyfinException) {
            assertTrue(e.message!!.startsWith("Can't reach the server"))
        }
    }

    @Test fun serverAddressesDefaultToHttps() {
        assertEquals("https://10.0.0.5:8096", JellyfinClient.normalizeServer("10.0.0.5:8096"))
        assertEquals("https://jf.local:8096", JellyfinClient.normalizeServer(" jf.local:8096/ "))
        assertEquals("http://192.168.1.5:8096", JellyfinClient.normalizeServer("HTTP://192.168.1.5:8096/"))
        assertEquals("https://jf.example/jellyfin", JellyfinClient.normalizeServer("https://jf.example/jellyfin/"))
        for (bad in listOf("", "  ", "https://", "http://", "ftp://x")) {
            try { JellyfinClient.normalizeServer(bad); fail("accepted $bad") } catch (_: JellyfinException) {}
        }
    }

    @Test fun plainHttpSignInRequiresSwitchAndHomeNetwork() {
        val http = FakeHttp(listOf("http://jf.local:8096/Users/AuthenticateByName" to (200 to
            """{"AccessToken":"tok123","ServerId":"s1","User":{"Id":"user1","Name":"Jeff"}}""")))

        // Home network with switch off -> refused before sending a request.
        try {
            JellyfinClient.signIn("http://192.168.1.5:8096", "jeff", "secret", "dev9", allowLanHttp = false, http = http)
            fail()
        } catch (e: PlainHttpRefused) {
            assertFalse(e.outsideHome)
        }
        assertTrue(http.requests.isEmpty())

        // Public host even with switch on -> refused before sending a request.
        try {
            JellyfinClient.signIn("http://example.org:8096", "jeff", "secret", "dev9", allowLanHttp = true, http = http)
            fail()
        } catch (e: PlainHttpRefused) {
            assertTrue(e.outsideHome)
        }
        assertTrue(http.requests.isEmpty())

        // Home host with switch on -> succeeds and preserves allowLanHttp.
        val lanAccount = JellyfinClient.signIn("http://jf.local:8096", "jeff", "secret", "dev9", allowLanHttp = true, http = http)
        assertEquals(JellyfinAccount("http://jf.local:8096", "user1", "Jeff", "tok123", "dev9", allowLanHttp = true), lanAccount)
        assertEquals(1, http.requests.size)
    }

    @Test fun clientMethodsRefuseDisallowedPlainHttp() {
        val http = FakeHttp(emptyList())

        val lanOff = JellyfinClient(JellyfinAccount("http://192.168.1.5:8096", "user1", "Jeff", "tok123", "dev9", allowLanHttp = false), http)
        for (call in listOf<() -> Unit>(
            { lanOff.views() },
            { lanOff.items("lib1") },
            { lanOff.imageBytes("item1", 180) },
            { lanOff.stopEncoding("sess1") },
            { lanOff.channels(0, 50) },
            { lanOff.favoriteChannels() },
            { lanOff.searchChannels("news") },
            { lanOff.channelsById(listOf("ch1")) },
            { lanOff.setFavorite("ch1", true) },
            { lanOff.openLiveStream("ch1", 4000, null) },
        )) {
            try { call(); fail() } catch (e: PlainHttpRefused) { assertFalse(e.outsideHome) }
        }
        // closeLiveStream never throws, and still refuses to send disallowed plain http.
        lanOff.closeLiveStream(JellyfinLiveStream("http://192.168.1.5:8096/x", "live1", "sess1", ""))

        val publicOn = JellyfinClient(JellyfinAccount("http://example.org:8096", "user1", "Jeff", "tok123", "dev9", allowLanHttp = true), http)
        for (call in listOf<() -> Unit>(
            { publicOn.views() },
            { publicOn.items("lib1") },
            { publicOn.imageBytes("item1", 180) },
            { publicOn.stopEncoding("sess1") },
            { publicOn.channels(0, 50) },
            { publicOn.favoriteChannels() },
            { publicOn.searchChannels("news") },
            { publicOn.channelsById(listOf("ch1")) },
            { publicOn.setFavorite("ch1", false) },
            { publicOn.openLiveStream("ch1", 0, null) },
        )) {
            try { call(); fail() } catch (e: PlainHttpRefused) { assertTrue(e.outsideHome) }
        }
        publicOn.closeLiveStream(JellyfinLiveStream("http://example.org:8096/x", "live1", "sess1", ""))

        assertTrue(http.requests.isEmpty())
    }

    @Test fun plainHttpRefusalHelperMatchesServerAndSwitch() {
        assertNull(JellyfinClient.plainHttpRefusal("https://", allowLanHttp = false))
        assertNull(JellyfinClient.plainHttpRefusal("jf.example:8096", allowLanHttp = false))
        assertEquals(false, JellyfinClient.plainHttpRefusal("http://192.168.1.5:8096", allowLanHttp = false)?.outsideHome)
        assertNull(JellyfinClient.plainHttpRefusal("http://192.168.1.5:8096", allowLanHttp = true))
        assertEquals(true, JellyfinClient.plainHttpRefusal("http://example.org:8096", allowLanHttp = true)?.outsideHome)
    }

    @Test fun viewsSkipMusicAndUseTheToken() {
        val http = FakeHttp(listOf("https://jf.example:8096/UserViews" to (200 to """{"Items":[
            {"Id":"m","Name":"Movies","CollectionType":"movies","IsFolder":true,"ImageTags":{"Primary":"x"}},
            {"Id":"a","Name":"Music","CollectionType":"music","IsFolder":true},
            {"Id":"t","Name":"Shows","CollectionType":"tvshows"}
        ],"TotalRecordCount":3}""")))
        val views = JellyfinClient(account, http).views()
        assertEquals(listOf("Movies", "Shows"), views.map { it.name })
        assertTrue(views.all { it.isFolder })
        assertTrue(views[0].hasImage); assertFalse(views[1].hasImage)
        assertTrue(http.requests.single().url.contains("userId=user1"))
        assertTrue(http.requests.single().headers.getValue("Authorization").contains("Token=\"tok123\""))
    }

    @Test fun oldServersGetTheOlderViewsRoute() {
        val http = FakeHttp(listOf(
            "https://jf.example:8096/UserViews" to (404 to ""),
            "https://jf.example:8096/Users/user1/Views" to (200 to """{"Items":[{"Id":"m","Name":"Movies","CollectionType":"movies"}]}"""),
        ))
        assertEquals(listOf("Movies"), JellyfinClient(account, http).views().map { it.name })
        assertEquals(2, http.requests.size)
    }

    @Test fun itemsKeepFoldersAndVideos() {
        val http = FakeHttp(listOf("https://jf.example:8096/Items" to (200 to """{"Items":[
            {"Id":"s","Name":"Some Show","Type":"Series","IsFolder":true},
            {"Id":"e","Name":"Pilot","Type":"Episode","IsFolder":false,"RunTimeTicks":26400000000,"SeriesName":"Some Show","ProductionYear":2021},
            {"Id":"b","Name":"A Book","Type":"Book","IsFolder":false},
            {"Id":"v","Name":"Clip","Type":"Other","MediaType":"Video","IsFolder":false}
        ]}""")))
        val items = JellyfinClient(account, http).items("lib1")
        assertEquals(listOf("Some Show", "Pilot", "Clip"), items.map { it.name })
        val ep = items[1]
        assertEquals(2_640_000L, ep.runtimeMs) // 44 minutes
        assertEquals(2021, ep.year); assertEquals("Some Show", ep.seriesName)
        assertNull(items[0].runtimeMs)
        assertTrue(http.requests.single().url.contains("ParentId=lib1"))
    }

    @Test fun errorsAndOddAnswers() {
        val client = JellyfinClient(account, FakeHttp(listOf("https://jf.example:8096/Items" to (500 to "oops"))))
        try { client.items("x"); fail() } catch (e: JellyfinException) { assertEquals(500, e.code) }
        val notJson = JellyfinClient(account, FakeHttp(listOf("https://jf.example:8096/Items" to (200 to "<html>"))))
        try { notJson.items("x"); fail() } catch (e: JellyfinException) { assertTrue(e.message!!.contains("isn't Jellyfin")) }
        assertEquals(emptyList<JellyfinItem>(), JellyfinClient.parseItems(JSONObject("{}"), views = false))
    }

    @Test fun streamUrlIsTheDirectFile() {
        assertEquals("https://jf.example:8096/Videos/e%201/stream?static=true&ApiKey=tok123", JellyfinClient(account).streamUrl("e 1"))
    }

    @Test fun urlHttpEnforcesHomeNetworkAndSameHostRedirects() {
        val lanOff = UrlJellyfinHttp(allowLanHttp = false)
        try {
            lanOff.request("GET", "http://192.168.1.5:8096/System/Info", emptyMap(), null)
            fail()
        } catch (e: PlainHttpRefused) {
            assertFalse(e.outsideHome)
        }

        val dnsPublic = UrlJellyfinHttp(allowLanHttp = true) { arrayOf(InetAddress.getByName("8.8.8.8")) }
        try {
            dnsPublic.request("GET", "http://jf.local:8096/System/Info", emptyMap(), null)
            fail()
        } catch (e: PlainHttpRefused) {
            assertTrue(e.outsideHome)
        }

        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            val t = thread {
                srv.accept().use { sock ->
                    sock.getInputStream().read(ByteArray(1024))
                    val reply = "HTTP/1.1 302 Found\r\nLocation: http://evil.org/steal\r\nContent-Length: 0\r\n\r\n"
                    sock.getOutputStream().write(reply.toByteArray())
                }
            }
            try {
                UrlJellyfinHttp(allowLanHttp = true).request("GET", "http://127.0.0.1:${srv.localPort}/a", emptyMap(), null)
                fail("cross-host redirect should be refused")
            } catch (e: IOException) {
                assertTrue(e.message!!.contains("redirect"))
            }
            t.join()
        }
    }

    @Test fun channelsPageRequestsLiveTvAndParsesFields() {
        val http = FakeHttp(listOf("https://jf.example:8096/LiveTv/Channels" to (200 to """{"Items":[
            {"Id":"c1","Name":"ARD","ChannelNumber":"1","Number":"99","CurrentProgram":{"Name":"Tagesschau"},"ImageTags":{"Primary":"p1"},"UserData":{"IsFavorite":true}},
            {"Id":"c2","Name":"ZDF","ChannelNumber":null,"Number":"2","CurrentProgram":null,"ImageTags":{},"UserData":{"IsFavorite":false}},
            {"Id":"c3","Name":"BBC","ChannelNumber":"  ","Number":" ","CurrentProgram":{"Name":"  "}},
            {"Name":"NoId"}
        ],"TotalRecordCount":5819}""")))
        val page = JellyfinClient(account, http).channels(startIndex = 50, limit = 25)
        assertEquals(5819, page.total)
        assertEquals(
            listOf(
                JellyfinChannel("c1", "ARD", "1", "Tagesschau", hasImage = true, favorite = true),
                JellyfinChannel("c2", "ZDF", "2", null, hasImage = false, favorite = false),
                JellyfinChannel("c3", "BBC", null, null, hasImage = false, favorite = false),
            ),
            page.channels,
        )
        val r = http.requests.single()
        assertEquals("GET", r.method)
        assertTrue(r.url.startsWith("https://jf.example:8096/LiveTv/Channels?"))
        assertTrue(r.url.contains("userId=user1"))
        assertTrue(r.url.contains("StartIndex=50"))
        assertTrue(r.url.contains("Limit=25"))
        assertTrue(r.url.contains("SortBy=SortName"))
        assertTrue(r.url.contains("AddCurrentProgram=true"))
        assertTrue(r.url.contains("EnableImageTypes=Primary"))
        assertTrue(r.url.contains("ImageTypeLimit=1"))
        assertTrue(r.headers.getValue("Authorization").contains("Token=\"tok123\""))
    }

    @Test fun favoriteChannelsRequestsFavoritesUpTo500() {
        val http = FakeHttp(listOf("https://jf.example:8096/LiveTv/Channels" to (200 to """{"Items":[
            {"Id":"f1","Name":"Arte","UserData":{"IsFavorite":true},"ImageTags":{"Primary":"img"}}
        ]}""")))
        val favs = JellyfinClient(account, http).favoriteChannels()
        assertEquals(listOf(JellyfinChannel("f1", "Arte", null, null, hasImage = true, favorite = true)), favs)
        val r = http.requests.single()
        assertEquals("GET", r.method)
        assertTrue(r.url.contains("userId=user1"))
        assertTrue(r.url.contains("IsFavorite=true"))
        assertTrue(r.url.contains("SortBy=SortName"))
        assertTrue(r.url.contains("AddCurrentProgram=true"))
        assertTrue(r.url.contains("Limit=500"))
    }

    @Test fun searchChannelsUsesItemsRouteAndSkipsBlankTerm() {
        val http = FakeHttp(listOf("https://jf.example:8096/Items" to (200 to """{"Items":[
            {"Id":"n1","Name":"BBC News","ChannelNumber":"42","UserData":{"IsFavorite":false}}
        ]}""")))
        val client = JellyfinClient(account, http)

        assertEquals(emptyList<JellyfinChannel>(), client.searchChannels(""))
        assertEquals(emptyList<JellyfinChannel>(), client.searchChannels("   "))
        assertTrue(http.requests.isEmpty())

        val found = client.searchChannels(" bbc news ", limit = 20)
        assertEquals(listOf(JellyfinChannel("n1", "BBC News", "42", null, hasImage = false, favorite = false)), found)
        val r = http.requests.single()
        assertEquals("GET", r.method)
        assertTrue(r.url.startsWith("https://jf.example:8096/Items?"))
        assertTrue(r.url.contains("userId=user1"))
        assertTrue(r.url.contains("searchTerm=bbc%20news"))
        assertTrue(r.url.contains("IncludeItemTypes=TvChannel"))
        assertTrue(r.url.contains("Recursive=true"))
        assertTrue(r.url.contains("Limit=20"))
    }

    @Test fun channelsByIdKeepsInputOrderAndDropsMissing() {
        val http = FakeHttp(listOf("https://jf.example:8096/Items" to (200 to """{"Items":[
            {"Id":"c1","Name":"One"},
            {"Id":"c2","Name":"Two"},
            {"Id":"c3","Name":"Three"}
        ]}""")))
        val client = JellyfinClient(account, http)

        assertEquals(emptyList<JellyfinChannel>(), client.channelsById(emptyList()))
        assertEquals(emptyList<JellyfinChannel>(), client.channelsById(listOf(" ", "")))
        assertTrue(http.requests.isEmpty())

        val result = client.channelsById(listOf("c3", "gone", "c1", "c2"))
        assertEquals(listOf("c3", "c1", "c2"), result.map { it.id })
        val r = http.requests.single()
        assertEquals("GET", r.method)
        assertTrue(r.url.contains("userId=user1"))
        assertTrue(r.url.contains("Ids=c3,gone,c1,c2"))
    }

    @Test fun setFavoritePostsOrDeletesAndFallsBackOn404() {
        val httpNew = FakeHttp(listOf("https://jf.example:8096/UserFavoriteItems/" to (204 to "")))
        val clientNew = JellyfinClient(account, httpNew)
        clientNew.setFavorite("ch 1", true)
        clientNew.setFavorite("ch1", false)
        assertEquals(2, httpNew.requests.size)
        assertEquals("POST", httpNew.requests[0].method)
        assertEquals("https://jf.example:8096/UserFavoriteItems/ch%201?userId=user1", httpNew.requests[0].url)
        assertEquals("DELETE", httpNew.requests[1].method)
        assertEquals("https://jf.example:8096/UserFavoriteItems/ch1?userId=user1", httpNew.requests[1].url)

        val httpOld = FakeHttp(listOf(
            "https://jf.example:8096/UserFavoriteItems/" to (404 to ""),
            "https://jf.example:8096/Users/user1/FavoriteItems/" to (200 to """{"IsFavorite":true}"""),
        ))
        val clientOld = JellyfinClient(account, httpOld)
        clientOld.setFavorite("ch1", true)
        clientOld.setFavorite("ch1", false)
        assertEquals(4, httpOld.requests.size)
        assertEquals("POST", httpOld.requests[1].method)
        assertEquals("https://jf.example:8096/Users/user1/FavoriteItems/ch1", httpOld.requests[1].url)
        assertEquals("DELETE", httpOld.requests[3].method)
        assertEquals("https://jf.example:8096/Users/user1/FavoriteItems/ch1", httpOld.requests[3].url)

        val httpErr = FakeHttp(listOf("https://jf.example:8096/UserFavoriteItems/" to (500 to "boom")))
        try {
            JellyfinClient(account, httpErr).setFavorite("ch1", true)
            fail()
        } catch (e: JellyfinException) {
            assertEquals(500, e.code)
        }
        assertEquals(1, httpErr.requests.size)
    }

    @Test fun openLiveStreamPostsProfileAndAddsApiKeyAndAudioIndex() {
        val http = FakeHttp(listOf("https://jf.example:8096/Items/ch1/PlaybackInfo" to (200 to """{
            "PlaySessionId":"ps42",
            "MediaSources":[{
                "LiveStreamId":"ls99",
                "TranscodingUrl":"/videos/ch1/master.m3u8?DeviceId=dev9&PlaySessionId=ps42&AudioStreamIndex=1",
                "MediaStreams":[
                    {"Type":"Video","Index":0,"Codec":"mpeg2video"},
                    {"Type":"Audio","Index":1,"Codec":"ac3","Language":"ger"},
                    {"Type":"Audio","Index":2,"Codec":"ac3","Language":"eng"}
                ]
            }]
        }""")))
        val stream = JellyfinClient(account, http).openLiveStream("ch1", maxKbps = 4000, audioLanguage = "ENG")
        assertEquals("ls99", stream.liveStreamId)
        assertEquals("ps42", stream.playSessionId)
        assertEquals(
            "https://jf.example:8096/videos/ch1/master.m3u8?DeviceId=dev9&PlaySessionId=ps42&AudioStreamIndex=2&ApiKey=tok123&AudioBitrate=192000&VideoBitrate=3808000",
            stream.url,
        )
        assertEquals("live, re-encoded by the server at most 4000 kbps, soundtrack ENG", stream.note)

        val r = http.requests.single()
        assertEquals("POST", r.method)
        assertTrue(r.url.startsWith("https://jf.example:8096/Items/ch1/PlaybackInfo?"))
        assertTrue(r.url.contains("userId=user1"))
        assertTrue(r.url.contains("AutoOpenLiveStream=true"))
        assertTrue(r.url.contains("MaxStreamingBitrate=4000000"))
        assertTrue(r.url.contains("EnableDirectPlay=false"))
        assertTrue(r.url.contains("EnableDirectStream=false"))

        val body = JSONObject(r.body!!)
        assertEquals("user1", body.getString("UserId"))
        assertEquals("dev9", body.getString("DeviceId"))
        assertEquals(4_000_000L, body.getLong("MaxStreamingBitrate"))
        val dp = body.getJSONObject("DeviceProfile")
        assertEquals(0, dp.getJSONArray("DirectPlayProfiles").length())
        val tp = dp.getJSONArray("TranscodingProfiles").getJSONObject(0)
        assertEquals("hls", tp.getString("Protocol"))
        assertEquals("ts", tp.getString("Container"))
        assertEquals("h264", tp.getString("VideoCodec"))
        assertEquals("aac", tp.getString("AudioCodec"))
        assertEquals("2", tp.getString("MaxAudioChannels"))
    }

    @Test fun openLiveStreamDefaultsBitrateKeepsExistingApiKeyGeneratesSessionAndIgnoresUnknownAudio() {
        val http = FakeHttp(listOf("https://jf.example:8096/Items/ch2/PlaybackInfo" to (200 to """{
            "MediaSources":[{
                "LiveStreamId":null,
                "TranscodingUrl":"/videos/ch2/master.m3u8?api_key=tok123&VideoCodec=h264",
                "MediaStreams":[{"Type":"Audio","Index":1,"Language":"ger"}]
            }]
        }""")))
        val stream = JellyfinClient(account, http).openLiveStream("ch2", maxKbps = 0, audioLanguage = "fra")
        assertNull(stream.liveStreamId)
        assertTrue(stream.playSessionId.isNotBlank())
        assertEquals("https://jf.example:8096/videos/ch2/master.m3u8?api_key=tok123&VideoCodec=h264&AudioBitrate=192000&VideoBitrate=7808000", stream.url)
        assertEquals("live, re-encoded by the server at most 8000 kbps", stream.note)

        val r = http.requests.single()
        assertTrue(r.url.contains("MaxStreamingBitrate=8000000"))
        assertEquals(8_000_000L, JSONObject(r.body!!).getLong("MaxStreamingBitrate"))
    }

    @Test fun openLiveStreamThrowsWithoutTranscodingUrl() {
        for (payload in listOf(
            """{"MediaSources":[{"LiveStreamId":"ls1"}]}""",
            """{"MediaSources":[{"LiveStreamId":"ls1","TranscodingUrl":null}]}""",
            """{"MediaSources":[]}""",
            """{}""",
        )) {
            val http = FakeHttp(listOf("https://jf.example:8096/Items/ch1/PlaybackInfo" to (200 to payload)))
            try {
                JellyfinClient(account, http).openLiveStream("ch1", 4000, null)
                fail("expected JellyfinException for $payload")
            } catch (e: JellyfinException) {
                assertEquals("The server can't re-encode this channel", e.message)
            }
        }
    }

    @Test fun closeLiveStreamClosesAndStopsEncodingToleratingEmptyBodyAndErrors() {
        // Normal close with 204 empty body on both calls.
        val httpOk = FakeHttp(listOf(
            "https://jf.example:8096/LiveStreams/Close" to (204 to ""),
            "https://jf.example:8096/Videos/ActiveEncodings" to (204 to ""),
        ))
        JellyfinClient(account, httpOk).closeLiveStream(JellyfinLiveStream("https://jf.example:8096/x", "ls 1", "ps1", ""))
        assertEquals(2, httpOk.requests.size)
        assertEquals("POST", httpOk.requests[0].method)
        assertEquals("https://jf.example:8096/LiveStreams/Close?liveStreamId=ls%201", httpOk.requests[0].url)
        assertEquals("DELETE", httpOk.requests[1].method)
        assertEquals("https://jf.example:8096/Videos/ActiveEncodings?DeviceId=dev9&PlaySessionId=ps1", httpOk.requests[1].url)

        // Without liveStreamId: skips /LiveStreams/Close, still stops encoding.
        val httpNoLiveId = FakeHttp(listOf("https://jf.example:8096/Videos/ActiveEncodings" to (204 to "")))
        JellyfinClient(account, httpNoLiveId).closeLiveStream(JellyfinLiveStream("https://jf.example:8096/x", null, "ps2", ""))
        assertEquals(1, httpNoLiveId.requests.size)
        assertEquals("DELETE", httpNoLiveId.requests[0].method)

        // Errors on /LiveStreams/Close do not stop ActiveEncodings, and IOExceptions are swallowed.
        val calls = ArrayList<String>()
        val failingHttp = JellyfinHttp { method, url, _, _ ->
            calls += "$method $url"
            throw IOException("network down")
        }
        JellyfinClient(account, failingHttp).closeLiveStream(JellyfinLiveStream("https://jf.example:8096/x", "ls9", "ps9", ""))
        assertEquals(2, calls.size)
        assertTrue(calls[0].startsWith("POST https://jf.example:8096/LiveStreams/Close?liveStreamId=ls9"))
        assertTrue(calls[1].startsWith("DELETE https://jf.example:8096/Videos/ActiveEncodings?"))
    }

    @Test fun urlHttpEmptyPostSendsContentLengthZeroAndHandles204() {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { srv ->
            var received = ""
            val t = thread {
                srv.accept().use { sock ->
                    val buf = ByteArray(2048)
                    val n = sock.getInputStream().read(buf)
                    if (n > 0) received = String(buf, 0, n)
                    sock.getOutputStream().write("HTTP/1.1 204 No Content\r\n\r\n".toByteArray())
                }
            }
            val (code, bytes) = UrlJellyfinHttp(allowLanHttp = true).request(
                "POST",
                "http://127.0.0.1:${srv.localPort}/LiveStreams/Close?liveStreamId=1",
                emptyMap(),
                null,
            )
            t.join()
            assertEquals(204, code)
            assertEquals(0, bytes.size)
            assertTrue(received.startsWith("POST /LiveStreams/Close?liveStreamId=1 "))
            assertTrue(received.contains("Content-Length: 0", ignoreCase = true))
        }
    }
}
