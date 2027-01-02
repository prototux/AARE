package net.prototux.aare.carplay.meeting.dns

import java.net.InetAddress

/** One service of this phone, as [instance] of [type], on [host]. */
internal class Announcement(type: DnsName, instance: String, host: String, port: Int, text: Map<String, String>, addresses: List<InetAddress>) {
    private val type = type
    private val its = type.child(instance)
    private val host = LOCAL.child(host)
    private val records = listOf(
        DnsRecord.Pointer(type, LONG, its), DnsRecord.Service(its, SHORT, this.host, port), DnsRecord.Text(its, LONG, text),
    ) + addresses.map { DnsRecord.Address(this.host, SHORT, it) }

    fun message(id: Int = 0, questions: List<DnsQuestion> = emptyList()) = DnsMessage(answer = true, questions = questions, records = records, id = id)

    /** It's over. */
    fun goodbye() = DnsMessage(answer = true, records = listOf(DnsRecord.Pointer(type, 0, its)))

    /** Whoever asks for any part gets all of it: the rest would be asked next. */
    fun answers(question: DnsQuestion): Boolean = question.name == type && question.type in setOf(DnsMessage.POINTER, DnsMessage.ANYTHING) ||
        question.name == its && question.type in setOf(DnsMessage.SERVICE, DnsMessage.TEXT, DnsMessage.ANYTHING) ||
        question.name == host && question.type in setOf(DnsMessage.ADDRESS, DnsMessage.ADDRESS6, DnsMessage.ANYTHING)

    companion object {
        val LOCAL = DnsName.of("local")
        private const val SHORT = 120L
        private const val LONG = 4500L
    }
}
