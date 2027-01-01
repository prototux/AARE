package net.prototux.aare.host.templates

import android.content.Context
import android.content.res.Resources
import android.view.inputmethod.InputMethodManager
import androidx.core.os.ConfigurationCompat
import java.util.Locale
import net.prototux.aare.Settings

/** The letters of one language on the car's keyboard, where the phone's keyboards have them. */
internal class KeyboardLayout(
    val language: String,
    val rows: List<String>,
    /** The language's letters without a key of their own: behind a long press on the one they are written like. */
    own: String = "",
    /** The mark beside the space bar, and those behind a long press on it. */
    val marks: String = ",'-;:",
) {
    private val locale = Locale.forLanguageTag(language)
    private val keys = rows.joinToString("")
    private val own = own.filter { it !in keys }

    /** Whether an address or a password can be typed with it. */
    val latin: Boolean = 'q' in keys

    /** Its name in the language itself, for the space bar. */
    val name: String = locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }

    /** [c] with Shift; the same when it becomes more than one letter (ß). */
    fun upper(c: String): String = c.uppercase(locale).takeIf { it.length == c.length } ?: c

    /** What a long press on [key] offers: the language's own letters, then others written like it, while keys for them are wide enough. */
    fun behind(key: Char): List<Char> {
        val (first, others) = LIKE.firstOrNull { it[0] == key }.orEmpty().drop(1).filter { it !in keys }.toList().partition { it in own }
        return if (latin) first + others.take((MOST_BEHIND - first.size).coerceAtLeast(0)) else first
    }

    /** The one letter of the language behind [key], for its corner. */
    fun hint(key: Char): Char? = behind(key).firstOrNull()?.takeIf { it in own }

    companion object {
        private val QWERTY = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        private val QWERTZ = listOf("qwertzuiop", "asdfghjkl", "yxcvbnm")

        private const val MOST_BEHIND = 10

        /** Letters written alike, by the key they are behind: the most used first. */
        private val LIKE = listOf(
            "aàáâäãåāăąæạảấầẩẫậắằẳẵặ", "cçćč", "dďđð", "eèéêëēėęěẹẻẽếềểễệ", "gğ", "iìíîïīįıịỉĩ", "lłľĺ", "nñńňņ",
            "oòóôöõøōőœơọỏốồổỗộớờởỡợ", "rřŕ", "sßśšşș", "tťțţþ", "uùúûüũūůűưụủứừửữự", "yýÿỳỵỷỹ", "zźžż",
            "гґ", "еёє", "иії", "ьъ", "ўў",
            "αά", "εέ", "ηή", "ιίϊΐ", "οό", "υύϋΰ", "ωώ",
            "اأإآ", "دذ", "وؤ", "يئى", "هة", "تط",
        )

        private val ENGLISH = KeyboardLayout("en", QWERTY)

        private val ALL = listOf(
            ENGLISH,
            KeyboardLayout("uk", listOf("йцукенгшщзхї", "фівапролджє", "ячсмитьбю"), "ґ", marks = "',-;:"),
            KeyboardLayout("de", listOf("qwertzuiopü", "asdfghjklöä", "yxcvbnmß")),
            KeyboardLayout("fr", listOf("azertyuiop", "qsdfghjklm", "wxcvbn"), "éèêëàâçùûüîïôœæÿ", marks = "',-;:"),
            KeyboardLayout("es", listOf("qwertyuiop", "asdfghjklñ", "zxcvbnm"), "áéíóúü"),
            KeyboardLayout("it", QWERTY, "àèéìòù", marks = "',-;:"),
            KeyboardLayout("pt", listOf("qwertyuiop", "asdfghjklç", "zxcvbnm"), "ãõáéíóúâêôà"),
            KeyboardLayout("nl", QWERTY, "éëïóöü"),
            KeyboardLayout("sv", listOf("qwertyuiopå", "asdfghjklöä", "zxcvbnm")),
            KeyboardLayout("fi", listOf("qwertyuiopå", "asdfghjklöä", "zxcvbnm")),
            KeyboardLayout("nb", listOf("qwertyuiopå", "asdfghjkløæ", "zxcvbnm")),
            KeyboardLayout("da", listOf("qwertyuiopå", "asdfghjklæø", "zxcvbnm")),
            KeyboardLayout("pl", QWERTY, "ąćęłńóśźż"),
            KeyboardLayout("cs", QWERTZ, "áčďéěíňóřšťúůýž"),
            KeyboardLayout("sk", QWERTZ, "áäčďéíľĺňóôŕšťúýž"),
            KeyboardLayout("hu", QWERTZ, "áéíóöőúüű"),
            KeyboardLayout("hr", QWERTZ, "čćđšž"),
            KeyboardLayout("ro", QWERTY, "ăâîșț"),
            KeyboardLayout("tr", listOf("qwertyuıopğü", "asdfghjklşi", "zxcvbnmöç")),
            KeyboardLayout("vi", QWERTY, "àáâãăạảấầẩẫậắằẳẵặđèéêẹẻẽếềểễệìíịỉĩòóôõơọỏốồổỗộớờởỡợùúũưụủứừửữựýỳỵỷỹ"),
            KeyboardLayout("ru", listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю"), "ё"),
            KeyboardLayout("be", listOf("йцукенгшўзх", "фывапролджэ", "ячсмітьбю"), "ё", marks = "',-;:"),
            KeyboardLayout("bg", listOf("явертъуиопч", "асдфгхйклшщ", "зьцжбнмю")),
            KeyboardLayout("sr", listOf("љњертзуиопш", "асдфгхјклчћ", "ѕџцвбнмђж")),
            KeyboardLayout("el", listOf("ςερτυθιοπ", "ασδφγηξκλ", "ζχψωβνμ"), "άέήίϊΐόύϋΰώ"),
            KeyboardLayout("he", listOf("קראטוןםפ", "שדגכעיחלךף", "זסבהנמצתץ")),
            KeyboardLayout("ar", listOf("ضصثقفغعهخحجد", "شسيبلاتنمكط", "ئءؤرىةوزظ"), "أإآذ", marks = "،؛؟"),
        )

        /** Java's old codes, and the languages typed on another's keyboard. */
        private val ALIASES = mapOf("iw" to "he", "no" to "nb", "nn" to "nb", "ca" to "es", "gl" to "es", "bs" to "hr", "sl" to "hr")

        /**
         * The keyboards for someone who uses [languages], in their order. One of them has Latin letters, for names
         * and addresses: English, where none of their own does, or none is known (Japanese, Chinese and Korean are typed
         * in more than letters, which this keyboard can't do).
         */
        fun of(languages: List<String>): List<KeyboardLayout> {
            val known = languages.map { ALIASES[it] ?: it }.distinct().mapNotNull { l -> ALL.firstOrNull { it.language == l } }
            return if (known.any { it.latin }) known else known + ENGLISH
        }

        /** The phone's languages, then those of its keyboards. */
        fun languages(context: Context): List<String> {
            // The phone's, not those AARE was given on its own: they say what the interface is in, not what is typed.
            val phone = ConfigurationCompat.getLocales(Resources.getSystem().configuration).let { l -> List(l.size()) { l[it]!!.language } }
            val typed = runCatching {
                val ime = context.getSystemService(InputMethodManager::class.java)
                ime.enabledInputMethodList.flatMap { ime.getEnabledInputMethodSubtypeList(it, true) }.filter { it.mode == "keyboard" }.map(::languageOf)
            }.getOrDefault(emptyList())
            return (phone + typed).filter { it.isNotEmpty() }.distinct()
        }

        @Suppress("DEPRECATION") // The only one until Android 7, and still set by some keyboards instead of the tag.
        private fun languageOf(type: android.view.inputmethod.InputMethodSubtype): String =
            Locale.forLanguageTag(type.languageTag.ifEmpty { type.locale.replace('_', '-') }).language
    }
}

/** The keyboards of the driver's languages, and the one in use: the same all over the car's screen. */
internal class KeyboardLanguages(context: Context) {
    private val settings = Settings(context)
    val all: List<KeyboardLayout> = KeyboardLayout.of(KeyboardLayout.languages(context))

    /** The one to begin with: the last one used, but Latin letters where only those will do ([latin]). */
    fun first(latin: Boolean): KeyboardLayout =
        (listOfNotNull(all.firstOrNull { it.language == settings.keyboardLanguage }) + all).first { it.latin || !latin }

    /** The one after [layout]. Kept for the next time, unless the field alone made it Latin. */
    fun next(layout: KeyboardLayout): KeyboardLayout =
        all[(all.indexOf(layout) + 1) % all.size].also { settings.keyboardLanguage = it.language }
}
