package com.example.stopper

import android.content.SharedPreferences

/** SharedPreferences im Speicher, damit die Tests ohne Android laufen. */
class FakeSharedPreferences : SharedPreferences {
    private val values = HashMap<String, Any?>()

    override fun getAll(): Map<String, *> = values
    override fun getString(key: String, def: String?) = values[key] as String? ?: def
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, def: Set<String>?) = values[key] as Set<String>? ?: def
    override fun getInt(key: String, def: Int) = values[key] as Int? ?: def
    override fun getLong(key: String, def: Long) = values[key] as Long? ?: def
    override fun getFloat(key: String, def: Float) = values[key] as Float? ?: def
    override fun getBoolean(key: String, def: Boolean) = values[key] as Boolean? ?: def
    override fun contains(key: String) = key in values
    override fun edit(): SharedPreferences.Editor = Editor()
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private inner class Editor : SharedPreferences.Editor {
        private val changes = ArrayList<() -> Unit>()
        private fun put(key: String, value: Any?) = apply { changes += { values[key] = value } }
        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: Set<String>?) = put(key, value?.toSet())
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = apply { changes += { values.remove(key) } }
        override fun clear() = apply { changes.add(0) { values.clear() } }
        override fun commit(): Boolean {
            changes.forEach { it() }
            return true
        }
        override fun apply() {
            commit()
        }
    }
}
