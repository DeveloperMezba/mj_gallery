package com.mudlej.mjgallery.feature.viewer

import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.library.ViewerWindow

internal class PinnedViewerRetention {
    private class Kept(val item: MediaTile, val previous: MediaKey?, val next: MediaKey?, var ordinal: Int = -1)

    private val kept = LinkedHashMap<MediaKey, Kept>()
    private val seen = HashSet<MediaKey>()

    fun fallbacks(anchor: MediaKey, pages: List<ViewerPage>): List<MediaTile> {
        val index = pages.indexOfFirst { it.media.key == anchor }
        if (index < 0) return emptyList()
        val after = pages.subList(index + 1, pages.size)
        val before = pages.subList(0, index).asReversed()
        return (0 until maxOf(after.size, before.size)).flatMap { listOfNotNull(after.getOrNull(it), before.getOrNull(it)) }
            .map { it.media }.filter { it.key !in kept }
    }

    fun forget(key: MediaKey) {
        kept.remove(key)
        seen.remove(key)
    }

    fun adjust(window: ViewerWindow, anchor: MediaTile, pages: List<ViewerPage>, pagesFirst: Int, keep: Boolean): ViewerWindow? {
        val pinned = window.before + listOfNotNull(window.current) + window.after
        pinned.forEach { seen += it.key; kept.remove(it.key) }
        if (window.anchorMember) kept.remove(anchor.key)
        if (window.anchorMember && window.current == null) return window.copy(count = window.count + kept.size)
        if (!window.anchorMember && anchor.key !in kept) {
            if (!keep || anchor.key !in seen) return if (keep) null else withoutAnchor(anchor.key, pages, window)
            val index = pages.indexOfFirst { it.media.key == anchor.key }
            kept[anchor.key] = Kept(anchor, pages.getOrNull(index - 1)?.media?.key, pages.getOrNull(index + 1)?.media?.key)
        }
        val list = splice(pinned)
        val center = window.current?.key.takeIf { window.anchorMember } ?: anchor.key
        val index = list.indexOfFirst { it.key == center }
        val start = window.ordinal - window.before.size
        val count = window.count + kept.size
        if (index < 0) return around(anchor.key, pages.map { it.media }, pagesFirst, count, window)
        var first = start
        kept.values.filter { entry -> entry.ordinal >= 0 && list.none { it.key == entry.item.key } }.map { it.ordinal }.sorted()
            .forEach { if (it <= first + index) first++ }
        list.forEachIndexed { at, tile -> kept[tile.key]?.ordinal = first + at }
        return centred(list, index, first, count, window)
    }

    private fun splice(pinned: List<MediaTile>): List<MediaTile> {
        val list = pinned.toMutableList()
        var pending = kept.values.filter { entry -> list.none { it.key == entry.item.key } }
        while (pending.isNotEmpty()) {
            val placed = pending.filter { entry ->
                val previous = list.indexOfFirst { it.key == entry.previous }
                val next = list.indexOfFirst { it.key == entry.next }
                when {
                    previous >= 0 -> list.add(previous + 1, entry.item)
                    next >= 0 -> list.add(next, entry.item)
                    else -> return@filter false
                }
                true
            }
            if (placed.isEmpty()) break
            pending = pending - placed.toSet()
        }
        return list
    }

    private fun withoutAnchor(anchor: MediaKey, pages: List<ViewerPage>, window: ViewerWindow): ViewerWindow {
        val index = pages.indexOfFirst { it.media.key == anchor }
        val media = pages.map { it.media }
        return window.copy(
            before = if (index < 0) emptyList() else media.subList(0, index),
            current = null,
            after = if (index < 0) emptyList() else media.subList(index + 1, media.size),
            anchorMember = true,
        )
    }

    private fun around(anchor: MediaKey, media: List<MediaTile>, first: Int, count: Int, window: ViewerWindow): ViewerWindow? {
        val index = media.indexOfFirst { it.key == anchor }
        return if (index < 0) null else centred(media, index, first, count, window)
    }

    private fun centred(list: List<MediaTile>, index: Int, first: Int, count: Int, window: ViewerWindow): ViewerWindow {
        val from = (index - SIDE).coerceAtLeast(0)
        val ordinal = (first.coerceAtLeast(0) + index).coerceAtMost(count - 1).coerceAtLeast(0)
        return window.copy(
            before = list.subList(from, index),
            current = list[index],
            after = list.subList(index + 1, (index + 1 + SIDE).coerceAtMost(list.size)),
            ordinal = ordinal,
            count = maxOf(count, ordinal + 1 + (list.size - index - 1).coerceAtMost(SIDE)),
            anchorMember = true,
        )
    }

    private companion object {
        const val SIDE = 12
    }
}
