package theeclecticdomain.lvarchiveplayer.data.user

import android.content.Context
import android.net.Uri
import android.util.Base64
import theeclecticdomain.lvarchiveplayer.R
import theeclecticdomain.lvarchiveplayer.data.preferences.PreferenceFileDataStore
import theeclecticdomain.lvarchiveplayer.util.TempCachePolicy
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.json.JSONArray
import org.json.JSONObject

object BackupRestoreManager {
    private const val FORMAT_ID = "archive_media_backup"
    private const val SCHEMA_VERSION = 1

    private const val APP_PREFS = "lv_app_prefs"
    private const val EBOOK_PROGRESS_PREFS = "ebook_progress"
    private const val READIUM_READER_PREFS = "readium_reader_prefs"
    private const val READIUM_PROGRESS_PREFS = "readium_reader_progress"

    private val PREF_FILES = listOf(
        APP_PREFS,
        EBOOK_PROGRESS_PREFS,
        READIUM_READER_PREFS,
        READIUM_PROGRESS_PREFS,
    )

    private const val LOCAL_LIBRARY_FILE = "local_library.json"
    private const val LOCAL_META_DIR = "local_meta"
    private const val LOCAL_COVERS_DIR = "local_covers"
    private const val EBOOK_CACHE_DIR = "ebooks_cache"

    data class ExportResult(
        val message: String,
        val backupBytes: Long,
    )

    data class RestoreResult(
        val message: String,
    )

    private data class TextFileEntry(
        val name: String,
        val text: String,
    )

    private data class BinaryFileEntry(
        val name: String,
        val bytes: ByteArray,
        val mimeType: String,
    )

    private data class StateSnapshot(
        val prefs: Map<String, Map<String, PrefEntry>>,
        val userDataJson: JSONObject,
        val localLibraryJson: String,
        val localMetaFiles: List<TextFileEntry>,
        val localCoverFiles: List<BinaryFileEntry>,
    )

    private data class ParsedBackup(
        val snapshot: StateSnapshot,
        val audioCacheManifest: JSONArray,
        val ebookCacheManifest: JSONArray,
    )

    private data class PrefEntry(
        val type: String,
        val value: Any,
    )

    class BackupException(message: String) : IllegalArgumentException(message)

    fun suggestedFileName(): String {
        val fmt = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        return "archive-media-backup-${fmt.format(Date())}.json"
    }

    fun exportToUri(context: Context, uri: Uri): ExportResult {
        val snapshot = captureState(context)
        val root = JSONObject().apply {
            put("format", FORMAT_ID)
            put("schema_version", SCHEMA_VERSION)
            put("package_name", context.packageName)
            put("created_at_ms", System.currentTimeMillis())
            put("created_at_utc", isoUtcNow())
            put("app_name", context.getString(R.string.app_name))
            put("prefs", prefsToJson(snapshot.prefs))
            put("user_data_room", snapshot.userDataJson)
            put("files", JSONObject().apply {
                put("local_library_json", snapshot.localLibraryJson)
                put("local_meta", textFilesToJson(snapshot.localMetaFiles))
                put("local_covers", binaryFilesToJson(snapshot.localCoverFiles))
            })
            put("manifests", JSONObject().apply {
                put("audio_cache", buildAudioCacheManifest(context))
                put("ebook_cache", buildEbookCacheManifest(context))
            })
        }

        val pretty = root.toString(2)
        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { out ->
            out.write(pretty)
        } ?: throw BackupException("Could not create the backup file.")

        val backupBytes = pretty.toByteArray(Charsets.UTF_8).size.toLong()
        return ExportResult(
            message = "Backup exported successfully.",
            backupBytes = backupBytes,
        )
    }

    fun restoreFromUri(context: Context, uri: Uri): RestoreResult {
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: throw BackupException("Could not open that backup file.")

        val parsed = parseAndValidate(context, raw)
        val previous = captureState(context)

        try {
            applyState(context, parsed.snapshot)
        } catch (t: Throwable) {
            runCatching { applyState(context, previous) }
            throw BackupException(t.message ?: "The backup could not be restored.")
        }

        return RestoreResult(
            message = "Backup restored successfully.",
        )
    }

    private fun captureState(context: Context): StateSnapshot {
        val prefs = PREF_FILES.associateWith { prefName -> readPrefs(context, prefName) }
        return StateSnapshot(
            prefs = prefs,
            userDataJson = UserDataStore.exportJson(context),
            // Kept for backward-compatible backup files. The active local index now lives in Room.
            localLibraryJson = readOptionalTextFile(File(context.filesDir, LOCAL_LIBRARY_FILE)),
            localMetaFiles = readTextFiles(File(context.filesDir, LOCAL_META_DIR)),
            localCoverFiles = readBinaryFiles(File(context.filesDir, LOCAL_COVERS_DIR)),
        )
    }

    private fun applyState(context: Context, snapshot: StateSnapshot) {
        snapshot.prefs.forEach { (prefName, entries) ->
            writePrefs(context, prefName, entries)
        }
        if (snapshot.userDataJson.length() > 0) {
            UserDataStore.restoreJson(context, snapshot.userDataJson)
        }

        writeOptionalTextFile(File(context.filesDir, LOCAL_LIBRARY_FILE), snapshot.localLibraryJson)
        replaceTextDirectory(File(context.filesDir, LOCAL_META_DIR), snapshot.localMetaFiles)
        replaceBinaryDirectory(File(context.filesDir, LOCAL_COVERS_DIR), snapshot.localCoverFiles)
    }

    private fun readPrefs(context: Context, prefName: String): Map<String, PrefEntry> {
        val all = PreferenceFileDataStore.snapshot(context, prefName)
        return all.toSortedMap().mapValues { (_, value) ->
            when (value) {
                is String -> PrefEntry("string", value)
                is Int -> PrefEntry("int", value)
                is Long -> PrefEntry("long", value)
                is Float -> PrefEntry("float", value.toDouble())
                is Boolean -> PrefEntry("boolean", value)
                is Set<*> -> PrefEntry("string_set", value.filterIsInstance<String>().sorted())
                null -> PrefEntry("string", "")
                else -> PrefEntry("string", value.toString())
            }
        }
    }

    private fun writePrefs(context: Context, prefName: String, entries: Map<String, PrefEntry>) {
        val values = linkedMapOf<String, Any?>()
        entries.toSortedMap().forEach { (key, entry) ->
            values[key] = when (entry.type) {
                "string" -> entry.value as String
                "int" -> (entry.value as Number).toInt()
                "long" -> (entry.value as Number).toLong()
                "float" -> (entry.value as Number).toFloat()
                "boolean" -> entry.value as Boolean
                "string_set" -> (entry.value as List<*>).filterIsInstance<String>().toSet()
                else -> throw BackupException("The backup contains an unsupported setting type.")
            }
        }
        PreferenceFileDataStore.replaceAll(context, prefName, values)
    }

    private fun prefsToJson(prefs: Map<String, Map<String, PrefEntry>>): JSONObject {
        val root = JSONObject()
        prefs.toSortedMap().forEach { (prefName, entries) ->
            val prefObj = JSONObject()
            entries.toSortedMap().forEach { (key, entry) ->
                prefObj.put(key, JSONObject().apply {
                    put("type", entry.type)
                    when (entry.type) {
                        "string_set" -> {
                            val arr = JSONArray()
                            (entry.value as List<*>).filterIsInstance<String>().forEach { arr.put(it) }
                            put("value", arr)
                        }
                        else -> put("value", entry.value)
                    }
                })
            }
            root.put(prefName, prefObj)
        }
        return root
    }

    private fun textFilesToJson(files: List<TextFileEntry>): JSONArray = JSONArray().apply {
        files.sortedBy { it.name.lowercase(Locale.US) }.forEach { entry ->
            put(JSONObject().apply {
                put("name", entry.name)
                put("text", entry.text)
            })
        }
    }

    private fun binaryFilesToJson(files: List<BinaryFileEntry>): JSONArray = JSONArray().apply {
        files.sortedBy { it.name.lowercase(Locale.US) }.forEach { entry ->
            put(JSONObject().apply {
                put("name", entry.name)
                put("mime_type", entry.mimeType)
                put("base64", Base64.encodeToString(entry.bytes, Base64.NO_WRAP))
            })
        }
    }

    private fun parseAndValidate(context: Context, raw: String): ParsedBackup {
        val root = try {
            JSONObject(raw)
        } catch (_: Throwable) {
            throw BackupException("That file is not a valid LV Archive Player backup.")
        }

        val format = root.optString("format", "")
        if (format != FORMAT_ID) {
            throw BackupException("That file is not a supported LV Archive Player backup.")
        }

        val schemaVersion = root.optInt("schema_version", -1)
        if (schemaVersion != SCHEMA_VERSION) {
            throw BackupException("This backup version is not supported by the current app build.")
        }

        val packageName = root.optString("package_name", "")
        if (packageName.isNotBlank() && packageName != context.packageName) {
            throw BackupException("This backup was created for a different app package.")
        }

        val prefsObj = root.optJSONObject("prefs")
            ?: throw BackupException("The backup is missing its settings data.")
        val filesObj = root.optJSONObject("files")
            ?: throw BackupException("The backup is missing its library metadata.")
        val userDataJson = root.optJSONObject("user_data_room") ?: JSONObject()
        val manifestsObj = root.optJSONObject("manifests") ?: JSONObject()

        val prefs = mutableMapOf<String, Map<String, PrefEntry>>()
        PREF_FILES.forEach { prefName ->
            val prefEntries = prefsObj.optJSONObject(prefName) ?: JSONObject()
            prefs[prefName] = parsePrefsObject(prefEntries)
        }

        val localLibraryJson = filesObj.optString("local_library_json", "")
        if (localLibraryJson.isNotBlank()) {
            runCatching { JSONArray(localLibraryJson) }
                .getOrElse { throw BackupException("The backup contains invalid local library metadata.") }
        }

        val localMeta = parseTextFiles(filesObj.optJSONArray("local_meta") ?: JSONArray(), requiredSuffix = ".chapters.json")
        val localCovers = parseBinaryFiles(filesObj.optJSONArray("local_covers") ?: JSONArray())

        return ParsedBackup(
            snapshot = StateSnapshot(
                prefs = prefs,
                userDataJson = userDataJson,
                localLibraryJson = localLibraryJson,
                localMetaFiles = localMeta,
                localCoverFiles = localCovers,
            ),
            audioCacheManifest = manifestsObj.optJSONArray("audio_cache") ?: JSONArray(),
            ebookCacheManifest = manifestsObj.optJSONArray("ebook_cache") ?: JSONArray(),
        )
    }

    private fun parsePrefsObject(prefObj: JSONObject): Map<String, PrefEntry> {
        val out = linkedMapOf<String, PrefEntry>()
        prefObj.keys().asSequence().toList().sorted().forEach { key ->
            val entryObj = prefObj.optJSONObject(key)
                ?: throw BackupException("The backup contains malformed settings data.")
            val type = entryObj.optString("type", "").trim()
            if (type.isBlank()) {
                throw BackupException("The backup contains malformed settings data.")
            }
            val value = when (type) {
                "string" -> entryObj.optString("value", "")
                "int" -> entryObj.optInt("value")
                "long" -> entryObj.optLong("value")
                "float" -> entryObj.optDouble("value")
                "boolean" -> entryObj.optBoolean("value")
                "string_set" -> {
                    val arr = entryObj.optJSONArray("value") ?: JSONArray()
                    (0 until arr.length()).map { idx -> arr.optString(idx, "") }
                }
                else -> throw BackupException("The backup contains an unsupported setting type.")
            }
            out[key] = PrefEntry(type = type, value = value)
        }
        return out
    }

    private fun parseTextFiles(arr: JSONArray, requiredSuffix: String): List<TextFileEntry> {
        val out = mutableListOf<TextFileEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
                ?: throw BackupException("The backup contains malformed local metadata.")
            val name = validateChildName(obj.optString("name", ""), requiredSuffix)
            val text = obj.optString("text", "")
            if (text.isNotBlank()) {
                runCatching { JSONArray(text) }
                    .getOrElse { throw BackupException("The backup contains malformed chapter metadata.") }
            }
            out += TextFileEntry(name = name, text = text)
        }
        return out
    }

    private fun parseBinaryFiles(arr: JSONArray): List<BinaryFileEntry> {
        val out = mutableListOf<BinaryFileEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
                ?: throw BackupException("The backup contains malformed local artwork.")
            val name = validateChildName(obj.optString("name", ""), null)
            val base64 = obj.optString("base64", "")
            val mime = obj.optString("mime_type", guessMimeType(name))
            val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }
                .getOrElse { throw BackupException("The backup contains unreadable cover art data.") }
            out += BinaryFileEntry(name = name, bytes = bytes, mimeType = mime)
        }
        return out
    }

    private fun validateChildName(raw: String, requiredSuffix: String?): String {
        val name = raw.trim()
        if (name.isBlank() || name.contains("/") || name.contains("\\") || name.contains("..")) {
            throw BackupException("The backup contains an unsafe file name.")
        }
        if (requiredSuffix != null && !name.endsWith(requiredSuffix)) {
            throw BackupException("The backup contains an unexpected metadata file.")
        }
        return name
    }

    private fun readOptionalTextFile(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        return runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
    }

    private fun writeOptionalTextFile(file: File, text: String) {
        if (text.isBlank()) {
            if (file.exists()) file.delete()
            return
        }
        file.parentFile?.mkdirs()
        val tmp = File(file.absolutePath + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    private fun readTextFiles(dir: File): List<TextFileEntry> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase(Locale.US) }?.mapNotNull { file ->
            runCatching { TextFileEntry(name = file.name, text = file.readText(Charsets.UTF_8)) }.getOrNull()
        } ?: emptyList()
    }

    private fun readBinaryFiles(dir: File): List<BinaryFileEntry> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()?.filter { it.isFile }?.sortedBy { it.name.lowercase(Locale.US) }?.mapNotNull { file ->
            runCatching {
                BinaryFileEntry(
                    name = file.name,
                    bytes = file.readBytes(),
                    mimeType = guessMimeType(file.name),
                )
            }.getOrNull()
        } ?: emptyList()
    }

    private fun replaceTextDirectory(dir: File, files: List<TextFileEntry>) {
        replaceDirectory(dir)
        if (files.isEmpty()) return
        dir.mkdirs()
        files.forEach { entry ->
            File(dir, entry.name).writeText(entry.text, Charsets.UTF_8)
        }
    }

    private fun replaceBinaryDirectory(dir: File, files: List<BinaryFileEntry>) {
        replaceDirectory(dir)
        if (files.isEmpty()) return
        dir.mkdirs()
        files.forEach { entry ->
            File(dir, entry.name).writeBytes(entry.bytes)
        }
    }

    private fun replaceDirectory(dir: File) {
        if (dir.exists()) dir.deleteRecursively()
    }

    private fun buildAudioCacheManifest(context: Context): JSONArray = JSONArray().apply {
        TempCachePolicy.cacheRoot(context)
            .listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.name.lowercase(Locale.US) }
            ?.forEach { file ->
                put(JSONObject().apply {
                    put("name", file.name)
                    put("size", file.length())
                    put("last_modified", file.lastModified())
                })
            }
    }

    private fun buildEbookCacheManifest(context: Context): JSONArray = JSONArray().apply {
        val root = File(context.filesDir, EBOOK_CACHE_DIR)
        root.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedBy { it.name.lowercase(Locale.US) }
            ?.forEach { dir ->
                val content = File(dir, "content.txt")
                val meta = File(dir, "meta.json")
                put(JSONObject().apply {
                    put("book_id", dir.name)
                    put("has_cached_text", content.exists() && content.length() > 0L)
                    put("cached_text_bytes", if (content.exists()) content.length() else 0L)
                    put("meta_json", if (meta.exists()) runCatching { meta.readText(Charsets.UTF_8) }.getOrDefault("") else "")
                })
            }
    }

    private fun guessMimeType(fileName: String): String = when {
        fileName.endsWith(".png", ignoreCase = true) -> "image/png"
        fileName.endsWith(".webp", ignoreCase = true) -> "image/webp"
        else -> "image/jpeg"
    }

    private fun isoUtcNow(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }
}
