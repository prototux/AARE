package net.prototux.aare

import android.content.SharedPreferences

/** SharedPreferences in memory: unit tests only see the platform's stubs. */
internal class MemoryPrefs : SharedPreferences {
    val map = mutableMapOf<String, Any?>()
    override fun getAll(): Map<String, *> = map.toMap()
    override fun getString(key: String, def: String?) = map[key] as String? ?: def
    override fun getStringSet(key: String, def: Set<String>?) = @Suppress("UNCHECKED_CAST") (map[key] as Set<String>? ?: def)
    override fun getInt(key: String, def: Int) = map[key] as Int? ?: def
    override fun getLong(key: String, def: Long) = map[key] as Long? ?: def
    override fun getFloat(key: String, def: Float) = map[key] as Float? ?: def
    override fun getBoolean(key: String, def: Boolean) = map[key] as Boolean? ?: def
    override fun contains(key: String) = key in map
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        val puts = mutableMapOf<String, Any?>()
        val removes = mutableSetOf<String>()
        override fun putString(k: String, v: String?): SharedPreferences.Editor { puts[k] = v; return this }
        override fun putStringSet(k: String, v: Set<String>?): SharedPreferences.Editor { puts[k] = v; return this }
        override fun putInt(k: String, v: Int): SharedPreferences.Editor { puts[k] = v; return this }
        override fun putLong(k: String, v: Long): SharedPreferences.Editor { puts[k] = v; return this }
        override fun putFloat(k: String, v: Float): SharedPreferences.Editor { puts[k] = v; return this }
        override fun putBoolean(k: String, v: Boolean): SharedPreferences.Editor { puts[k] = v; return this }
        override fun remove(k: String): SharedPreferences.Editor { removes += k; return this }
        override fun clear(): SharedPreferences.Editor { removes += map.keys; return this }
        override fun commit(): Boolean { this.apply(); return true }
        override fun apply() { removes.forEach { map.remove(it) }; map.putAll(puts) }
    }
}
