package com.mudlej.mjgallery.feature.browse

import com.mudlej.mjgallery.library.LibraryState

internal const val TIMELINE_OPEN_WINDOW_ITEMS = 60

internal fun timelineViewportDemand(
    lowestVisible: Int,
    highestVisible: Int,
    loaded: IntRange?,
    pagingFailed: () -> Boolean,
): Int? {
    if (lowestVisible > highestVisible) return null
    if (loaded != null && lowestVisible >= loaded.first && highestVisible <= loaded.last) return null
    val apart = loaded == null || highestVisible < loaded.first || lowestVisible > loaded.last
    return if (apart || pagingFailed()) lowestVisible + (highestVisible - lowestVisible) / 2 else null
}

internal fun TimelineLocalLayout.loadedOrdinals(): IntRange? {
    val first = slots.firstOrNull { it is TimelineLocalSlot.Media } as? TimelineLocalSlot.Media ?: return null
    val last = slots.last { it is TimelineLocalSlot.Media } as TimelineLocalSlot.Media
    return first.item.globalOrdinal..last.item.globalOrdinal
}

internal fun TimelineNavigation.lastOrdinalAtLine(line: Int): Int =
    minOf(ordinalAtLine(line) + columns, ordinal(dayAtLine(line) + 1)) - 1

internal class TimelineDemandGuard {
    var ordinal: Int? = null
        private set
    private var generationId: Long? = null

    fun accepts(
        content: TimelineScreenState.Content,
        library: LibraryState,
        ordinal: Int,
        identity: TimelineGenerationIdentity,
        revision: Long,
        opening: Boolean,
        loaded: IntRange? = null,
    ): Boolean = content.matches(library) && revision == content.presentationRevision &&
        identity.query == content.generationIdentity.query && ordinal in 0 until content.itemCount &&
        !suppresses(ordinal, identity.generationId, opening, content.navigationFailed, loaded)

    private fun suppresses(ordinal: Int, generationId: Long, opening: Boolean, navigationFailed: Boolean, loaded: IntRange?): Boolean {
        val last = this.ordinal ?: return false
        if (last / TIMELINE_OPEN_WINDOW_ITEMS == ordinal / TIMELINE_OPEN_WINDOW_ITEMS && (opening || navigationFailed)) {
            return true
        }
        val half = TIMELINE_OPEN_WINDOW_ITEMS / 2
        val dropped = loaded != null && (loaded.last < last - half || loaded.first >= last + half)
        return generationId == this.generationId && ordinal - last in -half until half && !dropped
    }

    fun demanded(ordinal: Int) {
        this.ordinal = ordinal
    }

    fun opened(generationId: Long, viewportOnly: Boolean) {
        this.generationId = if (viewportOnly) generationId else null
    }

    fun clear() {
        ordinal = null
    }
}
