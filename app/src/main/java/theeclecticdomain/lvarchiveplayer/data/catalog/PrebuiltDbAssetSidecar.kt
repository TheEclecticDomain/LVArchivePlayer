package theeclecticdomain.lvarchiveplayer.data.catalog

import android.content.Context
import theeclecticdomain.lvarchiveplayer.BuildConfig
import java.io.File
import org.json.JSONObject

internal data class PrebuiltDbAssetSidecarEntry(
    val assetName: String,
    val installedDbName: String,
    val assetIdentity: String,
    val assetUpdatedUtc: String,
    val installedLengthBytes: Long,
    val installedLastModifiedMs: Long,
)

/**
 * Small sidecar cache for metadata about a bundled prebuilt DB asset.
 *
 * The expensive path for catalog assets is copying the large asset into a probe file
 * just to open SQLite and read meta.updated_utc. This sidecar stores that metadata
 * after the asset has already been validated. On later process starts, the app can
 * skip the probe copy if both the APK/asset identity and installed DB file stats still
 * match the cached sidecar.
 */
internal object PrebuiltDbAssetSidecar {
    private const val SCHEMA_VERSION = 1
    private const val STALE_FILE_TIME_TOLERANCE_MS = 2_000L

    fun readFresh(
        context: Context,
        assetName: String,
        installedDbName: String,
        installedFile: File,
    ): PrebuiltDbAssetSidecarEntry? {
        if (!installedFile.exists() || installedFile.length() <= 0L) return null

        val sidecar = sidecarFile(context, installedDbName)
        if (!sidecar.exists() || sidecar.length() <= 0L) return null

        return runCatching {
            val obj = JSONObject(sidecar.readText())
            if (obj.optInt("schema_version", -1) != SCHEMA_VERSION) return@runCatching null
            if (obj.optString("asset_name") != assetName) return@runCatching null
            if (obj.optString("installed_db_name") != installedDbName) return@runCatching null

            val cachedAssetIdentity = obj.optString("asset_identity")
            if (cachedAssetIdentity.isBlank()) return@runCatching null
            if (cachedAssetIdentity != computeAssetIdentity(context, assetName)) return@runCatching null

            val cachedUpdatedUtc = obj.optString("asset_updated_utc")
            if (cachedUpdatedUtc.isBlank()) return@runCatching null

            val cachedInstalledLength = obj.optLong("installed_length_bytes", -1L)
            val cachedInstalledLastModified = obj.optLong("installed_last_modified_ms", -1L)

            if (cachedInstalledLength != installedFile.length()) return@runCatching null
            if (cachedInstalledLastModified <= 0L) return@runCatching null

            val timeDelta = kotlin.math.abs(cachedInstalledLastModified - installedFile.lastModified())
            if (timeDelta > STALE_FILE_TIME_TOLERANCE_MS) return@runCatching null

            PrebuiltDbAssetSidecarEntry(
                assetName = assetName,
                installedDbName = installedDbName,
                assetIdentity = cachedAssetIdentity,
                assetUpdatedUtc = cachedUpdatedUtc,
                installedLengthBytes = cachedInstalledLength,
                installedLastModifiedMs = cachedInstalledLastModified,
            )
        }.getOrNull()
    }

    fun write(
        context: Context,
        assetName: String,
        installedDbName: String,
        installedFile: File,
        assetUpdatedUtc: String,
    ) {
        if (assetUpdatedUtc.isBlank()) return
        if (!installedFile.exists() || installedFile.length() <= 0L) return

        val sidecar = sidecarFile(context, installedDbName)
        val tmp = File(sidecar.parentFile, sidecar.name + ".tmp")

        val obj = JSONObject()
            .put("schema_version", SCHEMA_VERSION)
            .put("asset_name", assetName)
            .put("installed_db_name", installedDbName)
            .put("asset_identity", computeAssetIdentity(context, assetName))
            .put("asset_updated_utc", assetUpdatedUtc)
            .put("installed_length_bytes", installedFile.length())
            .put("installed_last_modified_ms", installedFile.lastModified())
            .put("cached_at_ms", System.currentTimeMillis())

        runCatching {
            if (tmp.exists()) tmp.delete()
            tmp.writeText(obj.toString(2))
            if (sidecar.exists()) sidecar.delete()
            if (!tmp.renameTo(sidecar)) {
                tmp.copyTo(sidecar, overwrite = true)
                tmp.delete()
            }
        }.onFailure {
            runCatching { tmp.delete() }
        }
    }

    fun delete(context: Context, installedDbName: String) {
        runCatching { sidecarFile(context, installedDbName).delete() }
        runCatching { File(context.filesDir, "$installedDbName.asset.json.tmp").delete() }
    }

    private fun sidecarFile(context: Context, installedDbName: String): File =
        File(context.filesDir, "$installedDbName.asset.json")

    private fun computeAssetIdentity(context: Context, assetName: String): String {
        val sourceApk = runCatching { File(context.applicationInfo.sourceDir) }.getOrNull()
        val sourceApkLength = sourceApk?.length() ?: -1L
        val sourceApkLastModified = sourceApk?.lastModified() ?: -1L
        val assetLength = runCatching {
            context.assets.openFd(assetName).use { it.length }
        }.getOrDefault(-1L)

        return buildString {
            append("asset=").append(assetName)
            append("|asset_length=").append(assetLength)
            append("|apk_length=").append(sourceApkLength)
            append("|apk_last_modified=").append(sourceApkLastModified)
            append("|version_code=").append(BuildConfig.VERSION_CODE)
            append("|version_name=").append(BuildConfig.VERSION_NAME)
        }
    }
}
