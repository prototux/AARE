package net.prototux.aare.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RedactTest {
    @Test
    fun credentialHeadersAreMasked() {
        assertEquals("Authorization: ***", Redact.header(Header("Authorization", "Bearer abc")))
        assertEquals("X-API-Key: ***", Redact.header(Header("X-API-Key", "abc")))
        assertEquals("Cookie: ***", Redact.header(Header("Cookie", "s=1")))
        assertEquals("Accept: application/json", Redact.header(Header("Accept", "application/json")))
    }

    @Test
    fun urlsLoseUserInfoSecretParametersAndWebhookIds() {
        assertEquals("https://***@ha.local/api", Redact.url("https://jo:pw@ha.local/api"))
        assertEquals("https://ha.local/api/webhook/***", Redact.url("https://ha.local/api/webhook/gate-123"))
        assertEquals("https://ha.local/api/webhook/***?x=1", Redact.url("https://ha.local/api/webhook/gate-123?x=1"))
        assertEquals("https://e.org/v?token=***&room=1&api_key=***#top", Redact.url("https://e.org/v?token=abc&room=1&api_key=k#top"))
        assertEquals("/api/states/sensor.t", Redact.url("/api/states/sensor.t"))
    }

    @Test
    fun theLogKeepsAUrlsServerAndOnlyHarmlessPaths() {
        assertEquals("https://discord.com/***", Redact.logUrl("https://discord.com/api/webhooks/123/s3cret"))
        assertEquals("https://api.telegram.org/***", Redact.logUrl("https://api.telegram.org/bot1:AbC/sendMessage?chat_id=5&text=hi"))
        assertEquals("https://maker.ifttt.com/***", Redact.logUrl("https://maker.ifttt.com/trigger/gate/with/key/s3cret"))
        assertEquals("https://ntfy.sh/***", Redact.logUrl("https://ntfy.sh/my-topic"))
        assertEquals("https://***@ha.local/***", Redact.logUrl("https://jo:pw@ha.local/x"))
        assertEquals("/***", Redact.logUrl("/local/s3cret"))
        assertEquals("/***", Redact.logUrl("s3cret/open"))
        assertEquals("/***", Redact.logUrl("s3cret?u=http://e.org/x"))
        assertEquals("https://e.org?***", Redact.logUrl("https://e.org?k=1"))
        assertEquals("https://ha.local/api/services/cover/toggle?***", Redact.logUrl("https://ha.local/api/services/cover/toggle?x=1"))
        // What helps to find a mistake and tells nobody anything stays.
        assertEquals("https://ha.local/", Redact.logUrl("https://ha.local/"))
        assertEquals("/api/states/sensor.t", Redact.logUrl("/api/states/sensor.t"))
        assertEquals("http://ha.local:8123/api/services/cover/toggle", Redact.logUrl("http://ha.local:8123/api/services/cover/toggle"))
        assertEquals("https://ha.local/api/webhook/***", Redact.logUrl("https://ha.local/api/webhook/gate-123"))
    }

    @Test
    fun aSecretPathIsMaskedInAnErrorMessageToo() {
        val url = "https://discord.com/api/webhooks/123/s3cret?wait=1"
        assertEquals("IOException: https://discord.com***", Redact.text("IOException: $url", listOfNotNull(Redact.secretPath(url))))
        assertEquals(null, Redact.secretPath("https://ha.local/api/states/sensor.t"))
        assertEquals(null, Redact.secretPath("https://ha.local"))
    }

    @Test
    fun knownSecretsAreMaskedInFreeText() {
        val msg = Redact.text("connect to broker failed: pw=hunter22 for jo", listOf("hunter22", "", "ab"))
        assertEquals("connect to broker failed: pw=*** for jo", msg)
        assertFalse("hunter22" in msg)
        assertEquals("failed: POST https://ha/api/webhook/*** gave 500", Redact.webhooks("failed: POST https://ha/api/webhook/gate-1 gave 500"))
    }
}
