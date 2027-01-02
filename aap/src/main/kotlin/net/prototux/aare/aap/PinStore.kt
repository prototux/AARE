package net.prototux.aare.aap

import net.prototux.aare.link.UntrustedCar
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/**
 * The head unit certificates the user trusts. Open-source head units cannot be required to chain
 * to Google's CA, so each head unit is trusted by the SHA-256 of its leaf certificate instead.
 * A key can hold several: head units that report the same identity, or one whose certificate was
 * renewed and trusted again.
 */
interface PinStore {
    /** The trusted SHA-256 fingerprints (lowercase hex) of leaf certificates for [peerKey]; empty if none. */
    fun get(peerKey: String): Set<String>

    /** Whether the head unit at [peerKey] is trusted with the certificate [sha256]. A store may know it by another key too. */
    fun trusts(peerKey: String, sha256: String): Boolean = sha256 in get(peerKey)

    /** Trusts [sha256] for [peerKey], next to the ones already trusted. */
    fun add(peerKey: String, sha256: String)
}

/** A [PinStore] that lives only as long as the object, for tests and tools. */
class MemoryPinStore : PinStore {
    private val pins = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()
    override fun get(peerKey: String): Set<String> = pins[peerKey].orEmpty()
    override fun add(peerKey: String, sha256: String) = synchronized(pins) { pins[peerKey] = get(peerKey) + sha256 }
}

fun fingerprint(certificate: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02x".format(it) }

/** Who signed [certificate], for the log. Not the name on a self-signed one: that is the head unit's own, and can say anything. */
internal fun issuer(certificate: X509Certificate): String =
    if (certificate.issuerX500Principal == certificate.subjectX500Principal) "itself"
    else certificate.issuerX500Principal.name.take(120) // as long as the head unit likes

/**
 * Accepts the head unit certificate if its fingerprint is trusted for [peerKey]. With
 * [trustOnFirstUse], a key with nothing trusted yet trusts the first certificate it sees; otherwise
 * an unknown certificate is refused and [refusal] says which one, for the user to trust.
 * Only the leaf is compared: head units are not expected to chain to anything we know.
 * A first-use pin is only written by [commit], once the handshake has proven the peer holds the key.
 */
internal class PinningTrustManager(
    private val peerKey: String,
    private val pins: PinStore,
    private val trustOnFirstUse: Boolean,
) : X509TrustManager {
    /** Set when the head unit's certificate was refused. */
    @Volatile var refusal: UntrustedCar? = null
    /** Set when this side refused the head unit, whatever the reason. */
    @Volatile var refused = false
    /** Set when the head unit presented no certificate at all: there is nothing to trust. */
    @Volatile var noCertificate = false
    @Volatile private var pending: String? = null

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        try {
            val leaf = chain?.firstOrNull() ?: run {
                noCertificate = true
                throw CertificateException("head unit sent no certificate")
            }
            val actual = fingerprint(leaf)
            synchronized(pins) {
                val trusted = pins.get(peerKey)
                when {
                    pins.trusts(peerKey, actual) -> Unit
                    trustOnFirstUse && trusted.isEmpty() -> pending = actual
                    else -> {
                        refusal = UntrustedCar(peerKey, actual, changed = trusted.isNotEmpty(), issuer = issuer(leaf))
                        throw CertificateException("head unit certificate for ${ProtocolTrace.peer(peerKey)} not trusted (SHA-256 $actual)")
                    }
                }
            }
        } catch (e: Exception) {
            refused = true
            throw e
        }
    }

    /** Trusts the certificate seen during the handshake, if the head unit had none trusted yet. */
    fun commit() {
        synchronized(pins) {
            if (pins.get(peerKey).isEmpty()) pending?.let { pins.add(peerKey, it) }
        }
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}
