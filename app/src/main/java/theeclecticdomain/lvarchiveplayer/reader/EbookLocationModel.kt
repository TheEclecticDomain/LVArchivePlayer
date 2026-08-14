package theeclecticdomain.lvarchiveplayer.reader

import kotlin.math.roundToInt

data class ReadingPosition(
    val bookTextId: String,
    val chapterIndex: Int,
    val charOffsetInChapter: Int,
    val percentInChapter: Float,
)

data class ChapterBoundary(
    val index: Int,
    val startOffset: Int,
    val endOffset: Int,
    val title: String,
) {
    val length: Int get() = (endOffset - startOffset).coerceAtLeast(0)
}

object EbookLocationModel {
    private val chapterHeadingRegexes = listOf(
        Regex("""(?im)^\s*(chapter|book|part|section|letter|volume)\s+([0-9ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty)[^\n]{0,120}$"""),
        Regex("""(?im)^\s*(preface|prologue|epilogue|introduction|foreword|afterword)\s*$"""),
    )

    fun buildChapterBoundaries(text: String): List<ChapterBoundary> {
        if (text.isBlank()) return listOf(ChapterBoundary(0, 0, 0, "Book"))
        val starts = linkedSetOf<Int>()
        val titles = linkedMapOf<Int, String>()
        starts.add(0)
        titles[0] = "Start"

        for (regex in chapterHeadingRegexes) {
            regex.findAll(text).forEach { m ->
                val start = m.range.first.coerceAtLeast(0)
                starts.add(start)
                titles.putIfAbsent(start, m.value.trim().replace("\n", " "))
            }
        }

        val sorted = starts.toList().sorted()
        if (sorted.size <= 1) return listOf(ChapterBoundary(0, 0, text.length, "Book"))

        return sorted.mapIndexed { idx, start ->
            val end = if (idx + 1 < sorted.size) sorted[idx + 1] else text.length
            ChapterBoundary(
                index = idx,
                startOffset = start,
                endOffset = end.coerceAtLeast(start),
                title = titles[start].orEmpty().ifBlank { "Chapter ${idx + 1}" }
            )
        }
    }

    fun globalOffsetFromPosition(
        textLength: Int,
        chapters: List<ChapterBoundary>,
        position: ReadingPosition?,
    ): Int {
        if (position == null || textLength <= 0) return 0
        val chapter = chapters.getOrNull(position.chapterIndex) ?: chapters.lastOrNull() ?: return 0
        val rel = when {
            position.charOffsetInChapter > 0 -> position.charOffsetInChapter
            position.percentInChapter > 0f -> (chapter.length * position.percentInChapter).roundToInt()
            else -> 0
        }.coerceIn(0, chapter.length)
        return (chapter.startOffset + rel).coerceIn(0, textLength)
    }

    fun positionFromGlobalOffset(
        bookTextId: String,
        chapters: List<ChapterBoundary>,
        globalOffset: Int,
    ): ReadingPosition {
        val safeGlobal = globalOffset.coerceAtLeast(0)
        val chapter = chapters.lastOrNull { safeGlobal >= it.startOffset }
            ?: chapters.firstOrNull()
            ?: ChapterBoundary(0, 0, safeGlobal, "Book")
        val rel = (safeGlobal - chapter.startOffset).coerceIn(0, chapter.length)
        val pct = if (chapter.length > 0) rel.toFloat() / chapter.length.toFloat() else 0f
        return ReadingPosition(
            bookTextId = bookTextId,
            chapterIndex = chapter.index,
            charOffsetInChapter = rel,
            percentInChapter = pct.coerceIn(0f, 1f),
        )
    }
}
