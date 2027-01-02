package net.prototux.aare.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.json.JSONException
import org.json.JSONObject

/** Why a theme file can't be used, with the place in it. */
class ThemeException(message: String) : Exception(message)

/** Reads the fields of a theme file: a wrong value refuses the file, a name it doesn't know is kept in [ignored]. */
internal class FieldReader {
    val ignored = ArrayList<String>()

    /** Keys starting with "_" or "$" are comments. */
    fun ignoreAllBut(o: JSONObject, at: String, known: Set<String>) {
        for (key in o.keys()) if (key !in known && !key.startsWith("_") && !key.startsWith("$") && ignored.size < MAX_IGNORED) ignored += place(at, key.take(30))
    }

    fun section(o: JSONObject, key: String, at: String = ""): JSONObject? = when (val v = o.opt(key)) {
        null -> null
        is JSONObject -> v
        else -> throw ThemeException("${place(at, key)}: expected an object {…}")
    }

    /** One line of at most [max] letters; null when it isn't there or empty. */
    fun text(o: JSONObject, key: String, at: String, max: Int): String? = when (val v = o.opt(key)) {
        null -> null
        is String -> v.filterNot(Char::isISOControl).trim().take(max).trim().ifEmpty { null }
        else -> throw ThemeException("${place(at, key)}: expected a text")
    }

    fun flag(o: JSONObject, key: String, at: String): Boolean? = when (val v = o.opt(key)) {
        null -> null
        is Boolean -> v
        else -> throw ThemeException("${place(at, key)}: expected true or false")
    }

    fun whole(o: JSONObject, key: String, at: String, range: IntRange): Int? = when (val v = o.opt(key)) {
        null -> null
        is Int -> v.takeIf { it in range } ?: throw ThemeException("${place(at, key)}: expected ${range.first} to ${range.last}")
        else -> throw ThemeException("${place(at, key)}: expected a whole number")
    }

    private fun size(o: JSONObject, key: String, at: String, most: Float): Float? = when (val v = o.opt(key)) {
        null -> null
        is Number -> v.toFloat().takeIf { it in 0f..most } ?: throw ThemeException("${place(at, key)}: expected 0 to ${plain(most)}")
        else -> throw ThemeException("${place(at, key)}: expected a number")
    }

    fun <T : SkinChoice> choice(o: JSONObject, key: String, at: String, all: List<T>): T? = when (val v = o.opt(key)) {
        null -> null
        else -> all.firstOrNull { it.id == v } ?: throw ThemeException("${place(at, key)}: unknown ${quoted(v)} (${all.joinToString { it.id }})")
    }

    fun color(o: JSONObject, key: String, at: String, seeThrough: Boolean = false): Color? = when (val v = o.opt(key)) {
        null -> null
        else -> (v as? String)?.let { colorOf(it, seeThrough) }
            ?: throw ThemeException("${place(at, key)}: ${quoted(v)} isn't a color (#RRGGBB${if (seeThrough) " or #AARRGGBB" else ""})")
    }

    /** The choices of [part] that [o] makes, added to [known]. */
    fun choices(o: JSONObject, part: SkinPart, at: String, known: SkinChoices): SkinChoices =
        SkinKeys.all.filter { it.part == part }.fold(known) { all, key -> read(o, key, at)?.let { all.and(key, it) } ?: all }

    @Suppress("UNCHECKED_CAST") // each kind of values gives its own type
    private fun <T : Any> read(o: JSONObject, key: SkinKey<T>, at: String): T? = when (val v = key.values) {
        is SkinValues.OneOf<*> -> choice(o, key.name, at, v.all)
        is SkinValues.Flag -> flag(o, key.name, at)
        is SkinValues.Whole -> whole(o, key.name, at, v.range)
        is SkinValues.Size -> size(o, key.name, at, v.most.value)?.dp
    } as T?

    @Suppress("UNCHECKED_CAST") // [value] was read for [key]
    private fun <T : Any> SkinChoices.and(key: SkinKey<T>, value: Any): SkinChoices = with(key, value as T)

    companion object {
        private const val MAX_IGNORED = 20

        fun place(at: String, key: String) = if (at.isEmpty()) key else "$at.$key"

        fun quoted(v: Any) = "\"${v.toString().take(30)}\""

        /** [json]'s object; a [ThemeException] with the line and column where it isn't one. */
        fun parse(json: String): JSONObject = try {
            JSONObject(json)
        } catch (e: JSONException) {
            throw ThemeException("not valid JSON: ${syntaxError(e.message.orEmpty(), json)}")
        } catch (_: StackOverflowError) {
            throw ThemeException("nested too deep")
        }

        /** org.json's message without the file it quotes whole, its position as a line and a column. */
        private fun syntaxError(message: String, json: String): String {
            val what = message.substringBefore(" at ").lineSequence().firstOrNull().orEmpty().take(80).ifBlank { "can't be read" }
            val at = Regex("""at character (\d+)""").find(message)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, json.length) ?: return what
            val before = json.substring(0, at)
            return "$what (line ${before.count { it == '\n' } + 1}, column ${at - before.lastIndexOf('\n')})"
        }
    }
}
