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

    fun following(currentId: String, titles: List<String>, candidates: List<VideoItem>): List<VideoItem> {
        val identities = titles.mapNotNull { title ->
            val series = series(title) ?: return@mapNotNull null
            val episode = number(title) ?: return@mapNotNull null
            series to episode
        }.toMap()
        if (identities.isEmpty()) return emptyList()
        return candidates.mapNotNull { video ->
            val currentEpisode = identities[series(video.title)] ?: return@mapNotNull null
            val episode = number(video.title) ?: return@mapNotNull null
            if (video.id == currentId || episode <= currentEpisode) null else episode to video
        }.distinctBy { it.second.id }.sortedBy { it.first }.map { it.second }
    }
}
