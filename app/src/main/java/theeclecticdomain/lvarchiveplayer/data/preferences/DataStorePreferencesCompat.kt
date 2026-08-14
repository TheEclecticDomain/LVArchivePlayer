package theeclecticdomain.lvarchiveplayer.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Compatibility wrapper around Preferences DataStore.
 *
 * This class intentionally exposes SharedPreferences-shaped getters while the rest of the
 * app is migrated screen-by-screen. It must not block Compose or Activity startup.
 *
 * Reads are served from an in-memory cache seeded from legacy SharedPreferences, then refreshed
 * from DataStore on the IO scope. Writes update the cache immediately and persist on the IO scope.
 */
internal class DataStorePreferencesCompat(
    context: Context,
    private val storeName: String,
) {
    private val appContext: Context = context.applicationContext

    val all: Map<String, Any?>
        get() = PreferenceFileDataStore.snapshot(appContext, storeName)

    fun contains(key: String): Boolean = PreferenceFileDataStore.contains(appContext, storeName, key)

    fun getString(key: String, defValue: String?): String? =
        PreferenceFileDataStore.getString(appContext, storeName, key, defValue)

    fun getBoolean(key: String, defValue: Boolean): Boolean =
        PreferenceFileDataStore.getBoolean(appContext, storeName, key, defValue)

    fun getInt(key: String, defValue: Int): Int =
        PreferenceFileDataStore.getInt(appContext, storeName, key, defValue)

    fun getLong(key: String, defValue: Long): Long =
        PreferenceFileDataStore.getLong(appContext, storeName, key, defValue)

    fun getFloat(key: String, defValue: Float): Float =
        PreferenceFileDataStore.getFloat(appContext, storeName, key, defValue)

    fun getStringSet(key: String, defValue: Set<String>?): Set<String>? =
        PreferenceFileDataStore.getStringSet(appContext, storeName, key, defValue)

    fun edit(): DataStorePreferencesEditor = DataStorePreferencesEditor(appContext, storeName)
}

internal sealed interface PreferenceCompatOp {
    data object Clear : PreferenceCompatOp
    data class Remove(val key: String) : PreferenceCompatOp
    data class StringOp(val key: String, val value: String?) : PreferenceCompatOp
    data class BooleanOp(val key: String, val value: Boolean) : PreferenceCompatOp
    data class IntOp(val key: String, val value: Int) : PreferenceCompatOp
    data class LongOp(val key: String, val value: Long) : PreferenceCompatOp
    data class FloatOp(val key: String, val value: Float) : PreferenceCompatOp
    data class StringSetOp(val key: String, val value: Set<String>) : PreferenceCompatOp
}

internal class DataStorePreferencesEditor(
    private val context: Context,
    private val storeName: String,
) {
    private val ops = mutableListOf<PreferenceCompatOp>()

    fun clear(): DataStorePreferencesEditor = apply { ops += PreferenceCompatOp.Clear }
    fun remove(key: String): DataStorePreferencesEditor = apply { ops += PreferenceCompatOp.Remove(key) }
    fun putString(key: String, value: String?): DataStorePreferencesEditor = apply { ops += PreferenceCompatOp.StringOp(key, value) }
    fun putBoolean(key: String, value: Boolean): DataStorePreferencesEditor = apply { ops += PreferenceCompatOp.BooleanOp(key, value) }
    fun putInt(key: String, value: Int): DataStorePreferencesEditor = apply { ops += PreferenceCompatOp.IntOp(key, value) }
    fun putLong(key: String, value: Long): DataStorePreferencesEditor = apply { ops += PreferenceCompatOp.LongOp(key, value) }
    fun putFloat(key: String, value: Float): DataStorePreferencesEditor = apply { ops += PreferenceCompatOp.FloatOp(key, value) }
    fun putStringSet(key: String, value: Set<String>): DataStorePreferencesEditor = apply { ops += PreferenceCompatOp.StringSetOp(key, value) }

    fun apply() {
        commit()
    }

    fun commit(): Boolean = runCatching {
        PreferenceFileDataStore.applyOperations(context, storeName, ops.toList())
    }.isSuccess
}

internal object PreferenceFileDataStore {
    private const val MIGRATED_KEY = "__datastore_migrated_from_shared_preferences_v1"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stores = ConcurrentHashMap<String, DataStore<Preferences>>()
    private val caches = ConcurrentHashMap<String, ConcurrentHashMap<String, Any>>()
    private val primed = ConcurrentHashMap<String, Boolean>()
    private val generations = ConcurrentHashMap<String, AtomicLong>()

    private fun cacheFor(name: String): ConcurrentHashMap<String, Any> =
        caches.getOrPut(name) { ConcurrentHashMap() }

    private fun generationFor(name: String): AtomicLong =
        generations.getOrPut(name) { AtomicLong(0L) }

    private fun dataStore(context: Context, name: String): DataStore<Preferences> {
        val appContext = context.applicationContext
        return stores.getOrPut(name) {
            PreferenceDataStoreFactory.create(
                scope = scope,
                produceFile = { appContext.preferencesDataStoreFile(name) }
            )
        }
    }

    private suspend fun ensureMigrated(context: Context, name: String) {
        val store = dataStore(context, name)
        val marker = booleanPreferencesKey(MIGRATED_KEY)
        val current = store.data.first()
        if (current[marker] == true) return

        val legacy = context.getSharedPreferences(name, Context.MODE_PRIVATE).all
        store.edit { prefs ->
            legacy.forEach { (key, value) ->
                writeValueToPrefs(prefs, key, value)
            }
            prefs[marker] = true
        }
    }

    private fun prime(context: Context, name: String) {
        val appContext = context.applicationContext
        val cache = cacheFor(name)
        if (primed.putIfAbsent(name, true) == null) {
            val legacy = appContext.getSharedPreferences(name, Context.MODE_PRIVATE).all
            legacy.forEach { (key, value) ->
                normalizedCacheValue(value)?.let { cache[key] = it }
            }

            val seenGeneration = generationFor(name).get()
            scope.launch {
                runCatching {
                    ensureMigrated(appContext, name)
                    val snapshot = dataStore(appContext, name).data.first()
                    if (generationFor(name).get() == seenGeneration) {
                        cache.clear()
                        snapshot.asMap().forEach { (key, value) ->
                            if (key.name != MIGRATED_KEY) {
                                normalizedCacheValue(value)?.let { cache[key.name] = it }
                            }
                        }
                    }
                }
            }
        }
    }

    fun snapshot(context: Context, name: String): Map<String, Any?> {
        prime(context, name)
        return cacheFor(name)
            .filterKeys { it != MIGRATED_KEY }
            .mapValues { it.value }
            .toSortedMap()
    }

    fun contains(context: Context, name: String, key: String): Boolean {
        prime(context, name)
        return cacheFor(name).containsKey(key)
    }

    fun getString(context: Context, name: String, key: String, defValue: String?): String? {
        prime(context, name)
        return cacheFor(name)[key] as? String ?: defValue
    }

    fun getBoolean(context: Context, name: String, key: String, defValue: Boolean): Boolean {
        prime(context, name)
        return cacheFor(name)[key] as? Boolean ?: defValue
    }

    fun getInt(context: Context, name: String, key: String, defValue: Int): Int {
        prime(context, name)
        return cacheFor(name)[key] as? Int ?: defValue
    }

    fun getLong(context: Context, name: String, key: String, defValue: Long): Long {
        prime(context, name)
        return cacheFor(name)[key] as? Long ?: defValue
    }

    fun getFloat(context: Context, name: String, key: String, defValue: Float): Float {
        prime(context, name)
        return cacheFor(name)[key] as? Float ?: defValue
    }

    fun getStringSet(context: Context, name: String, key: String, defValue: Set<String>?): Set<String>? {
        prime(context, name)
        @Suppress("UNCHECKED_CAST")
        return (cacheFor(name)[key] as? Set<String>) ?: defValue
    }

    fun applyOperations(context: Context, name: String, ops: List<PreferenceCompatOp>) {
        prime(context, name)
        generationFor(name).incrementAndGet()

        applyOpsToCache(cacheFor(name), ops)

        val appContext = context.applicationContext
        applyOpsToSharedPreferences(appContext, name, ops)
        scope.launch {
            runCatching {
                ensureMigrated(appContext, name)
                dataStore(appContext, name).edit { prefs ->
                    applyOpsToPrefs(prefs, ops)
                    prefs[booleanPreferencesKey(MIGRATED_KEY)] = true
                }
            }
        }
    }

    fun replaceAll(context: Context, name: String, values: Map<String, Any?>) {
        prime(context, name)
        generationFor(name).incrementAndGet()

        val cache = cacheFor(name)
        cache.clear()
        values.forEach { (key, value) ->
            normalizedCacheValue(value)?.let { cache[key] = it }
        }

        val appContext = context.applicationContext
        replaceSharedPreferences(appContext, name, values)
        scope.launch {
            runCatching {
                val store = dataStore(appContext, name)
                store.edit { prefs ->
                    prefs.clear()
                    values.forEach { (key, value) ->
                        writeValueToPrefs(prefs, key, value)
                    }
                    prefs[booleanPreferencesKey(MIGRATED_KEY)] = true
                }
            }
        }
    }

    private fun applyOpsToCache(cache: ConcurrentHashMap<String, Any>, ops: List<PreferenceCompatOp>) {
        ops.forEach { op ->
            when (op) {
                PreferenceCompatOp.Clear -> cache.clear()
                is PreferenceCompatOp.Remove -> cache.remove(op.key)
                is PreferenceCompatOp.StringOp -> {
                    if (op.value == null) cache.remove(op.key) else cache[op.key] = op.value
                }
                is PreferenceCompatOp.BooleanOp -> cache[op.key] = op.value
                is PreferenceCompatOp.IntOp -> cache[op.key] = op.value
                is PreferenceCompatOp.LongOp -> cache[op.key] = op.value
                is PreferenceCompatOp.FloatOp -> cache[op.key] = op.value
                is PreferenceCompatOp.StringSetOp -> cache[op.key] = op.value.toSet()
            }
        }
    }

    private fun applyOpsToSharedPreferences(context: Context, name: String, ops: List<PreferenceCompatOp>) {
        val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
        ops.forEach { op ->
            when (op) {
                PreferenceCompatOp.Clear -> editor.clear()
                is PreferenceCompatOp.Remove -> editor.remove(op.key)
                is PreferenceCompatOp.StringOp -> {
                    if (op.value == null) editor.remove(op.key) else editor.putString(op.key, op.value)
                }
                is PreferenceCompatOp.BooleanOp -> editor.putBoolean(op.key, op.value)
                is PreferenceCompatOp.IntOp -> editor.putInt(op.key, op.value)
                is PreferenceCompatOp.LongOp -> editor.putLong(op.key, op.value)
                is PreferenceCompatOp.FloatOp -> editor.putFloat(op.key, op.value)
                is PreferenceCompatOp.StringSetOp -> editor.putStringSet(op.key, op.value)
            }
        }
        editor.apply()
    }

    private fun replaceSharedPreferences(context: Context, name: String, values: Map<String, Any?>) {
        val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
        values.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Double -> editor.putFloat(key, value.toFloat())
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                is List<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
                null -> Unit
                else -> editor.putString(key, value.toString())
            }
        }
        editor.apply()
    }

    private fun applyOpsToPrefs(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        ops: List<PreferenceCompatOp>,
    ) {
        ops.forEach { op ->
            when (op) {
                PreferenceCompatOp.Clear -> prefs.clear()
                is PreferenceCompatOp.Remove -> prefs.removeAnyTypedKey(op.key)
                is PreferenceCompatOp.StringOp -> {
                    if (op.value == null) prefs.remove(stringPreferencesKey(op.key))
                    else prefs[stringPreferencesKey(op.key)] = op.value
                }
                is PreferenceCompatOp.BooleanOp -> prefs[booleanPreferencesKey(op.key)] = op.value
                is PreferenceCompatOp.IntOp -> prefs[intPreferencesKey(op.key)] = op.value
                is PreferenceCompatOp.LongOp -> prefs[longPreferencesKey(op.key)] = op.value
                is PreferenceCompatOp.FloatOp -> prefs[floatPreferencesKey(op.key)] = op.value
                is PreferenceCompatOp.StringSetOp -> prefs[stringSetPreferencesKey(op.key)] = op.value
            }
        }
    }

    private fun normalizedCacheValue(value: Any?): Any? =
        when (value) {
            null -> null
            is String -> value
            is Boolean -> value
            is Int -> value
            is Long -> value
            is Float -> value
            is Double -> value.toFloat()
            is Set<*> -> value.filterIsInstance<String>().toSet()
            is List<*> -> value.filterIsInstance<String>().toSet()
            else -> value.toString()
        }

    private fun writeValueToPrefs(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        key: String,
        value: Any?,
    ) {
        when (value) {
            is String -> prefs[stringPreferencesKey(key)] = value
            is Boolean -> prefs[booleanPreferencesKey(key)] = value
            is Int -> prefs[intPreferencesKey(key)] = value
            is Long -> prefs[longPreferencesKey(key)] = value
            is Float -> prefs[floatPreferencesKey(key)] = value
            is Double -> prefs[floatPreferencesKey(key)] = value.toFloat()
            is Set<*> -> prefs[stringSetPreferencesKey(key)] = value.filterIsInstance<String>().toSet()
            is List<*> -> prefs[stringSetPreferencesKey(key)] = value.filterIsInstance<String>().toSet()
            null -> Unit
            else -> prefs[stringPreferencesKey(key)] = value.toString()
        }
    }
}

private fun androidx.datastore.preferences.core.MutablePreferences.removeAnyTypedKey(key: String) {
    remove(stringPreferencesKey(key))
    remove(booleanPreferencesKey(key))
    remove(intPreferencesKey(key))
    remove(longPreferencesKey(key))
    remove(floatPreferencesKey(key))
    remove(stringSetPreferencesKey(key))
}
