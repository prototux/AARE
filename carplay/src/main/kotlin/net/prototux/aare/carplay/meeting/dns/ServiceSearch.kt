package net.prototux.aare.carplay.meeting.dns

import java.net.Inet6Address
import java.net.InetAddress
import net.prototux.aare.carplay.meeting.CarRecord
import net.prototux.aare.carplay.meeting.Receiver

/** Puts a service of [type] together from the pieces that arrive, in any order. One thread at a time. */
internal class ServiceSearch(private val type: DnsName, /** The number of the car's network here. */ private val scope: Int, private val onFound: (CarRecord) -> Unit) {
    private class Found { var service: DnsRecord.Service? = null; var text: Map<String, String>? = null; var told: String? = null }
    private val found = LinkedHashMap<DnsName, Found>()
    private val addresses = HashMap<DnsName, LinkedHashSet<InetAddress>>()

    fun take(message: DnsMessage) {
        for (r in message.records) when (r) {
            is DnsRecord.Pointer -> if (r.name == type) { if (r.seconds == 0L) found -= r.to else if (r.to !in found && found.size < MOST) found[r.to] = Found() }
            is DnsRecord.Address -> if (r.seconds > 0 && addresses.size < MOST) addresses.getOrPut(r.name) { LinkedHashSet() }.let { if (it.size < MOST) it += scoped(r.address) }
            else -> Unit
        }
        for (r in message.records) when (r) {
            is DnsRecord.Service -> found[r.name]?.service = r
            is DnsRecord.Text -> found[r.name]?.text = r.entries
            else -> Unit
        }
        for (one in found.values) {
            val service = one.service ?: continue
            val text = one.text ?: continue
            // Those of this network alone first: they are the ones that always answer.
            val at = addresses[service.host]?.sortedByDescending { it.isLinkLocalAddress } ?: continue
            val told = "${service.port} $at $text"
            if (one.told == told) continue
            one.told = told
            onFound(CarRecord(Receiver(at, service.port), text))
        }
    }

    /** What to ask now: for all there are, and for the pieces still missing of those known. */
    fun questions(): List<DnsQuestion> = listOf(DnsQuestion(type, DnsMessage.POINTER)) + found.flatMap { (name, one) ->
        val host = one.service?.host
        listOfNotNull(
            DnsQuestion(name, DnsMessage.SERVICE).takeIf { one.service == null }, DnsQuestion(name, DnsMessage.TEXT).takeIf { one.text == null },
            host?.takeIf { it !in addresses }?.let { DnsQuestion(it, DnsMessage.ADDRESS) }, host?.takeIf { it !in addresses }?.let { DnsQuestion(it, DnsMessage.ADDRESS6) },
        )
    }

    private fun scoped(a: InetAddress) = if (a is Inet6Address && a.isLinkLocalAddress) Inet6Address.getByAddress(null, a.address, scope) else a

    private companion object { const val MOST = 16 }
}
