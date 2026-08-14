package theeclecticdomain.lvarchiveplayer.data.catalog

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal enum class CatalogReadinessPhase {
    Idle,
    Preparing,
    Ready,
    Failed
}

internal enum class CatalogComponentReadiness {
    Waiting,
    Preparing,
    Ready,
    Failed
}

internal data class CatalogReadinessState(
    val phase: CatalogReadinessPhase = CatalogReadinessPhase.Idle,
    val message: String = "Preparing offline catalogs…",
    val audiobooks: CatalogComponentReadiness = CatalogComponentReadiness.Waiting,
    val books: CatalogComponentReadiness = CatalogComponentReadiness.Waiting,
    val catalogUpdatedUtc: String = "",
    val bookTextUpdatedUtc: String = "",
    val error: String? = null,
) {
    val isReady: Boolean
        get() = phase == CatalogReadinessPhase.Ready

    val isFailed: Boolean
        get() = phase == CatalogReadinessPhase.Failed
}

/**
 * Process-wide readiness state for the bundled LibriVox + Book Text catalogs.
 *
 * MainActivity can start preparation after setContent, while composables collect [state]
 * to show that search/browse data is still being installed or verified. The actual work
 * always runs on Dispatchers.IO so it cannot block the first frame.
 */
internal object CatalogReadiness {
    private val startLock = Any()

    @Volatile
    private var isRunningOrComplete: Boolean = false

    private val _state = MutableStateFlow(CatalogReadinessState())
    val state: StateFlow<CatalogReadinessState> = _state.asStateFlow()

    suspend fun prepare(context: Context, force: Boolean = false) {
        synchronized(startLock) {
            if (!force && isRunningOrComplete) return
            isRunningOrComplete = true
        }

        withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            var current = CatalogReadinessState(
                phase = CatalogReadinessPhase.Preparing,
                message = "Preparing LibriVox audiobook catalog…",
                audiobooks = CatalogComponentReadiness.Preparing,
                books = CatalogComponentReadiness.Waiting,
            )
            _state.value = current

            val catalogUpdatedUtc = try {
                CatalogDb.installOrUpdateMainSafe(appContext)
                CatalogDb.getCachedUpdatedUtc(appContext).ifBlank {
                    CatalogDb.getMetaMainSafe(appContext, "updated_utc")
                }
            } catch (t: Throwable) {
                publishFailure(
                    current.copy(audiobooks = CatalogComponentReadiness.Failed),
                    "LibriVox catalog could not be prepared.",
                    t
                )
                return@withContext
            }

            current = current.copy(
                message = "Preparing Book Text catalog…",
                audiobooks = CatalogComponentReadiness.Ready,
                books = CatalogComponentReadiness.Preparing,
                catalogUpdatedUtc = catalogUpdatedUtc,
            )
            _state.value = current

            val bookTextUpdatedUtc = try {
                BookTextDb.installOrUpdateMainSafe(appContext)
                BookTextDb.getCachedUpdatedUtc(appContext).ifBlank {
                    BookTextDb.getMetaMainSafe(appContext, "updated_utc")
                }
            } catch (t: Throwable) {
                publishFailure(
                    current.copy(books = CatalogComponentReadiness.Failed),
                    "Book Text catalog could not be prepared.",
                    t
                )
                return@withContext
            }

            _state.value = current.copy(
                phase = CatalogReadinessPhase.Ready,
                message = "Offline catalogs ready.",
                audiobooks = CatalogComponentReadiness.Ready,
                books = CatalogComponentReadiness.Ready,
                bookTextUpdatedUtc = bookTextUpdatedUtc,
                error = null,
            )
        }
    }

    private fun publishFailure(
        base: CatalogReadinessState,
        message: String,
        throwable: Throwable?,
    ) {
        _state.value = base.copy(
            phase = CatalogReadinessPhase.Failed,
            message = message,
            error = throwable?.message ?: throwable?.javaClass?.simpleName ?: "Unknown catalog error",
        )
        synchronized(startLock) {
            isRunningOrComplete = false
        }
    }
}
