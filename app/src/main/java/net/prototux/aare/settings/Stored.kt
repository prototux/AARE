package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/*
 * Settings as delegated properties: `var videos: Boolean by prefs.boolean("videos", false)`. Each read
 * asks the store, as another instance of the same settings may have written since.
 */

internal fun SharedPreferences.boolean(key: String, default: Boolean) = stored({ getBoolean(key, default) }) { putBoolean(key, it) }

internal fun SharedPreferences.int(key: String, default: Int) = stored({ getInt(key, default) }) { putInt(key, it) }

/** Kept within [range], both as it's read and as it's written. */
internal fun SharedPreferences.int(key: String, default: Int, range: IntRange) =
    stored({ getInt(key, default).coerceIn(range) }) { putInt(key, it.coerceIn(range)) }

internal fun SharedPreferences.long(key: String, default: Long) = stored({ getLong(key, default) }) { putLong(key, it) }

internal fun SharedPreferences.float(key: String, default: Float) = stored({ getFloat(key, default) }) { putFloat(key, it) }

internal fun SharedPreferences.text(key: String, default: String) = stored({ getString(key, null) ?: default }) { putString(key, it) }

/** Null when it isn't set; setting null removes it. */
internal fun SharedPreferences.textOrNull(key: String) = stored({ getString(key, null) }) { if (it == null) remove(key) else putString(key, it) }

/** Written as a copy: the store must not keep a set the caller goes on changing. */
internal fun SharedPreferences.texts(key: String) = stored<Set<String>>({ getStringSet(key, null).orEmpty() }) { putStringSet(key, HashSet(it)) }

/** In order, as one text with [separator] between them; [default] only as long as nothing is stored. */
internal fun SharedPreferences.list(key: String, separator: Char, vararg default: String) =
    stored({ getString(key, null)?.split(separator)?.filter { it.isNotBlank() } ?: default.asList() }) { putString(key, it.joinToString(separator.toString())) }

private fun <T> SharedPreferences.stored(read: SharedPreferences.() -> T, write: SharedPreferences.Editor.(T) -> Unit) = object : ReadWriteProperty<Any, T> {
    override fun getValue(thisRef: Any, property: KProperty<*>): T = read()
    override fun setValue(thisRef: Any, property: KProperty<*>, value: T) = edit { write(value) }
}
