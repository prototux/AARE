package net.prototux.aare.service

import net.prototux.aare.R
import net.prototux.aare.link.PhoneRefused
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the phone says to do with the cable after a car turned its certificate down. */
class ReplugAdviceTest {
    private val said = PhoneRefused(explicit = true, words = "refused (status -3)")

    @Test fun aCarOnUsbThatRefusedIsPluggedInAgain() {
        assertEquals(R.string.notif_replug, replugAdvice(LinkKind.USB, said, sameNext = false))
    }

    @Test fun withNothingElseToOfferACertificateIsDownloadedFirst() {
        assertEquals(R.string.notif_replug_download, replugAdvice(LinkKind.USB, said, sameNext = true))
    }

    /** Another certificate has the same dates problem when it's the car's clock that is wrong. */
    @Test fun aCarThatMindsTheDatesIsOnlyPluggedInAgain() {
        for (dates in listOf(PhoneRefused(explicit = true, notYetValid = true, words = ""), PhoneRefused(explicit = true, expired = true, words = "")))
            assertEquals(R.string.notif_replug, replugAdvice(LinkKind.USB, dates, sameNext = true))
    }

    @Test fun aDroppedLinkIsNoRefusal() {
        assertNull(replugAdvice(LinkKind.USB, PhoneRefused(explicit = false, words = "hung up"), sameNext = false))
    }

    @Test fun thereIsNoCableWithoutUsb() {
        for (kind in listOf(LinkKind.WIRELESS, LinkKind.HEAD_UNIT_SERVER, null)) assertNull(replugAdvice(kind, said, sameNext = true))
    }
}
