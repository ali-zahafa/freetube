package com.tensei.freetube

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

internal object PersonalFeed {
    private const val PREFIX = "local-interests:"

    fun standardToken(token: String?) = token?.takeUnless { it.startsWith(PREFIX) }

    fun topics(searches: List<String>, channels: List<String>): List<String> {
        val recent = searches.map { it.trim() }.filter { it.isNotEmpty() }.take(8)
        return buildList {
            for (i in 0 until maxOf(recent.size, channels.size)) {
                recent.getOrNull(i)?.let { add(it) }
                channels.getOrNull(i)?.let { add(it) }
            }
        }.distinctBy { it.lowercase(Locale.ROOT) }
    }

    private const val HOME = "local-home:"
    private data class Source(val query: String, val token: String? = null)

    // Rotate through interests, returning each source to the queue with its own continuation.
    suspend fun home(next: String?): FeedPage? {
        val queue = when {
            next == null -> {
                val watches = try { WatchHistory.recommendationTopics() }
                    catch (_: android.database.sqlite.SQLiteException) { emptyList() }
                val interests = topics(SearchHistory.queries, watches)
                val visits = SearchHistory.visitedChannels()
                val mixed = (listOfNotNull(SearchHistory.queries.firstOrNull(), watches.firstOrNull(), visits.firstOrNull()) +
                    topics(interests, visits) + interests).distinctBy { it.lowercase(Locale.ROOT) }
                if (mixed.isEmpty()) return null
                val discovery = InnerTube.POPULAR_TOPICS.random()
                (mixed.take(3) + discovery + mixed.drop(3)).distinctBy { it.lowercase(Locale.ROOT) }
                    .map { Source(it) }
            }
            next.startsWith(HOME) -> {
                val rows = JSONArray(next.removePrefix(HOME))
                List(rows.length()) { i ->
                    val row = rows.getJSONArray(i)
                    Source(row.getString(0), row.optString(1).takeIf { it.isNotEmpty() })
                }
            }
            else -> return null
        }
        val batch = queue.take(4)
        val pages = coroutineScope {
            batch.map { source -> async {
                try { Result.success(InnerTube.search(source.query, null, source.token)) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { Result.failure(e) }
            } }.awaitAll()
        }
        if (pages.all { it.isFailure }) throw pages.first().exceptionOrNull()!!
        val remaining = queue.drop(batch.size).toMutableList()
        val lists = pages.mapIndexed { i, result ->
            val source = batch[i]
            val page = result.getOrNull()
            if (page == null) remaining.add(source)
            else page.next?.takeIf { it != source.token }?.let { remaining.add(source.copy(token = it)) }
            page?.videos.orEmpty()
        }
        val watched = WatchHistory.progress.value.keys
        val items = LinkedHashMap<String, VideoItem>()
        for (i in 0 until lists.maxOf { it.size }) {
            for (list in lists) list.getOrNull(i)?.takeUnless { it.id in watched }?.let { items.putIfAbsent(it.id, it) }
        }
        val rows = JSONArray()
        for (source in remaining) rows.put(JSONArray().put(source.query).apply { source.token?.let { put(it) } })
        return FeedPage(items.values.toList(), if (remaining.isEmpty()) null else HOME + rows)
    }

    suspend fun page(token: String?, shorts: Boolean, excluded: Set<String>): FeedPage? {
        val offset = when {
            token == null -> 0
            token.startsWith(PREFIX) -> token.removePrefix(PREFIX).toIntOrNull() ?: return null
            else -> return null
        }
        val channels = try {
            WatchHistory.recommendationTopics()
        } catch (_: android.database.sqlite.SQLiteException) {
            emptyList()
        }
        val interests = topics(SearchHistory.queries, channels)
        val selected = interests.drop(offset).take(2)
        if (selected.isEmpty()) return null
        val watched = WatchHistory.progress.value.keys
        val lists = coroutineScope {
            selected.map { topic ->
                async {
                    try {
                        if (shorts) {
                            val request = JSONObject().put("query", "$topic #shorts")
                            InnerTube.parseShorts(InnerTube.postAny("search", request)).videos
                        } else {
                            YouTube.search(topic)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        val items = LinkedHashMap<String, VideoItem>()
        for (index in 0 until lists.maxOf { it.size }) {
            for (list in lists) {
                val item = list.getOrNull(index) ?: continue
                if (item.id !in watched && item.id !in excluded) items.putIfAbsent(item.id, item)
            }
        }
        if (items.isEmpty()) return null
        val next = offset + selected.size
        return FeedPage(items.values.toList(), PREFIX + if (next < interests.size) next.toString() else "end")
    }
}
