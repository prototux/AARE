package net.prototux.aare.host

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import java.text.Normalizer

/** One number of a contact. [kind] is its type in English if it's a common one, [label] as the phone names it. */
internal data class ContactNumber(val name: String, val number: String, val label: String, val kind: String?, val preferred: Boolean)

/** What [pickNumber] found for a name the driver said. */
internal sealed interface NumberPick {
    data class One(val name: String, val number: String) : NumberPick
    /** Several contacts match: their names. */
    data class WhichContact(val names: List<String>) : NumberPick
    /** The contact has several numbers and none is preferred: what tells them apart, without the numbers. */
    data class WhichNumber(val name: String, val labels: List<String>) : NumberPick
    data object None : NumberPick
}

internal object ContactNumbers {
    /** The numbers of every contact the phone finds for [name]. Blocking. */
    fun find(context: Context, name: String): List<ContactNumber> = runCatching {
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(name))
        val columns = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY)
        context.contentResolver.query(uri, columns, null, null, null)?.use { c ->
            buildList {
                while (size < MAX_ROWS && c.moveToNext()) {
                    val type = c.getInt(2)
                    add(ContactNumber(
                        name = c.getString(0).orEmpty(),
                        number = c.getString(1).orEmpty(),
                        label = Phone.getTypeLabel(context.resources, type, c.getString(3)).toString(),
                        kind = when (type) {
                            Phone.TYPE_MOBILE -> "mobile"
                            Phone.TYPE_HOME -> "home"
                            Phone.TYPE_WORK, Phone.TYPE_WORK_MOBILE -> "work"
                            else -> null
                        },
                        preferred = c.getInt(4) != 0,
                    ))
                }
            }
        }
    }.getOrNull().orEmpty()

    private const val MAX_ROWS = 200
}

/**
 * The number to call for [name] among [found], of the [type] the driver named if any. Anything but a
 * single answer is a question back: a call must not go to someone the driver didn't mean.
 */
internal fun pickNumber(found: List<ContactNumber>, name: String, type: String): NumberPick {
    val wanted = plain(name)
    if (wanted.isEmpty()) return NumberPick.None
    val usable = found.filter { it.name.isNotBlank() && dialable(it.number) != null }
    val matching = usable.filter { plain(it.name) == wanted }.ifEmpty { usable.filter { plain(it.name).contains(wanted) } }
    val names = matching.map { it.name }.distinctBy(::plain)
    if (names.isEmpty()) return NumberPick.None
    if (names.size > 1) return NumberPick.WhichContact(names.take(MAX_CHOICES))

    // The same number is often there twice, from two accounts: with and without the country code, too.
    val numbers = matching.sortedByDescending { it.preferred }.distinctBy { dialable(it.number)!!.takeLast(9) }
    val labelled = numbers.map { n ->
        val alike = numbers.count { it.label.equals(n.label, ignoreCase = true) } > 1
        (if (alike) "${n.label} …${dialable(n.number)!!.takeLast(2)}" else n.label) to n
    }
    val t = plain(type)
    val ofType = when {
        t.isEmpty() -> labelled
        else -> labelled.filter { plain(it.first) == t }.ifEmpty { labelled.filter { (label, n) -> n.kind == t || plain(label).contains(t) } }
    }
    val one = ofType.singleOrNull() ?: ofType.singleOrNull { it.second.preferred }
    return if (one != null) NumberPick.One(names[0], dialable(one.second.number)!!)
    else NumberPick.WhichNumber(names[0], ofType.ifEmpty { labelled }.map { it.first }.take(MAX_CHOICES))
}

/**
 * [raw] as it can be dialled, digits and a leading '+', or null if it isn't a phone number. A '*' or '#'
 * makes it a code for the network ("**21*…#" forwards every call), which nobody gets to dial from here.
 */
internal fun dialable(raw: String): String? {
    val s = raw.trim()
    // Letters neither: a vanity number without them would be somebody else's.
    if (s.any { it == '*' || it == '#' || it.isLetter() }) return null
    // What follows is dialled once the call is answered (an extension): left out.
    val digits = s.substringBefore(',').substringBefore(';').filter { it in '0'..'9' }
    if (digits.isEmpty() || digits.length > MAX_DIGITS) return null
    return if (s.startsWith("+")) "+$digits" else digits
}

/** Without accents, capitals and double spaces: speech recognition writes "Helene" for Hélène. */
private fun plain(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase().trim().replace(SPACES, " ")

private val MARKS = Regex("\\p{Mn}+")
private val SPACES = Regex("\\s+")
private const val MAX_CHOICES = 6
private const val MAX_DIGITS = 20
