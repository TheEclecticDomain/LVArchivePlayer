package theeclecticdomain.lvarchiveplayer.playback.tts

import android.content.Context
import theeclecticdomain.lvarchiveplayer.data.catalog.BookTextDb
import theeclecticdomain.lvarchiveplayer.local.LocalLibrary

internal fun BookTextDb.BookDetails.toTtsSpec(pairedAudiobookId: String? = null): TtsBookSpec? {
    val source = textUrl?.takeIf { it.isNotBlank() }
        ?: htmlUrl?.takeIf { it.isNotBlank() }
        ?: epubUrl?.takeIf { it.isNotBlank() }
        ?: return null
    val format = when {
        source.lowercase().endsWith(".epub") -> "epub"
        source.lowercase().endsWith(".html") || source.lowercase().endsWith(".htm") -> "html"
        else -> "txt"
    }
    return TtsBookSpec(
        bookId = id,
        title = title,
        author = author,
        coverUrl = coverUrl,
        sourceUrl = source,
        formatHint = format,
        language = language,
        sourceBadge = TtsSourceBadge.BOOK_TEXT,
        pairedAudiobookId = pairedAudiobookId,
    )
}

internal fun LocalLibrary.Item.toTtsSpec(): TtsBookSpec? {
    val source = bookUri?.takeIf { it.isNotBlank() } ?: return null
    return TtsBookSpec(
        bookId = id,
        title = title,
        author = null,
        coverUrl = coverUri,
        sourceUrl = source,
        formatHint = when {
            source.lowercase().endsWith(".epub") || ext == "epub" -> "epub"
            source.lowercase().endsWith(".html") || source.lowercase().endsWith(".htm") -> "html"
            else -> "txt"
        },
        language = null,
        sourceBadge = TtsSourceBadge.LOCAL,
        pairedAudiobookId = if (canListen()) id else null,
    )
}

internal fun startTtsPlayer(context: Context, spec: TtsBookSpec, progress: Float? = null) {
    context.startActivity(TtsPlayerActivity.newIntent(context, spec, progress))
}
