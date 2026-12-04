package com.tensei.freetube

internal object TvChannelQueue {
    private val episode = Regex("""(?:الحلق[ةه]|حلق[ةه]|\bep(?:isode)?\.?|\be|ح)\s*[-:#]?\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val words = Regex("""[\p{L}\d]+""")
    private val ignored = setOf("مسلسل", "برنامج", "كاملة", "كامل", "الحلقة", "episode", "series", "hd", "مترجم", "مترجمة")
    private fun normalized(title: String) = title.lowercase().map {
        it.digitToIntOrNull()?.digitToChar() ?: it
    }.joinToString("")

    private fun number(title: String) = episode.find(normalized(title))?.groupValues?.get(1)?.toIntOrNull()

    fun series(title: String): String? {
        val normalized = normalized(title)
        val match = episode.find(normalized) ?: return null
        fun clean(part: String) = words.findAll(part).map { it.value }.filter { it !in ignored }.toList()
        val before = clean(normalized.substring(0, match.range.first))
        val terms = before.ifEmpty { clean(normalized.substring(match.range.last + 1).substringBefore('|')) }
        return terms.joinToString(" ").ifBlank { null }
    }

    fun following(current: VideoItem, uploads: List<VideoItem>, searchHits: List<VideoItem>): List<VideoItem> {
        val series = series(current.title)
        val number = number(current.title)
        val index = uploads.indexOfFirst { it.id == current.id }
        val order = if (index < 0) uploads else uploads.take(index).asReversed() + uploads.drop(index + 1)
        if (series == null || number == null) return order.filter { it.id != current.id }.distinctBy { it.id }
        return (order + searchHits).distinctBy { it.id }.filter { video ->
            val title = series(video.title)
            video.id != current.id && title != null && title == series && (number(video.title) ?: -1) > number
        }.sortedBy { number(it.title) }
    }
}
