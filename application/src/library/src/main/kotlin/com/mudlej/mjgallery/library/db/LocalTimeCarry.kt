package com.mudlej.mjgallery.library.db

internal fun MediaItemEntity.carriedFrom(indexed: MediaItemEntity?, trashed: TrashItemEntity?, fileDated: Boolean): MediaItemEntity =
    carried(dateAdded, generationModified, dateTakenMillis, timelineInstant, indexed, trashed, fileDated)
        ?.let { copy(timelineInstant = it, timelineSortInstant = descendingTimelineComponent(it)) } ?: this

internal fun TrashItemEntity.carriedFrom(indexed: MediaItemEntity?, trashed: TrashItemEntity?, fileDated: Boolean): TrashItemEntity =
    carried(dateAdded, generationModified, dateTakenMillis, timelineInstant, indexed, trashed, fileDated)
        ?.let { copy(timelineInstant = it) } ?: this

private fun carried(
    dateAdded: Long,
    generation: Long,
    taken: Long?,
    instant: Long,
    indexed: MediaItemEntity?,
    trashed: TrashItemEntity?,
    fileDated: Boolean,
): Long? {
    if (fileDated) return null
    fun carries(previousAdded: Long, previousGeneration: Long, previousTaken: Long?) = previousAdded == dateAdded &&
        (previousGeneration == generation || previousTaken == taken)
    val previous = indexed?.takeIf { carries(it.dateAdded, it.generationModified, it.dateTakenMillis) }?.timelineInstant
        ?: trashed?.takeIf { carries(it.dateAdded, it.generationModified, it.dateTakenMillis) }?.timelineInstant
    return previous?.takeIf { it != instant }
}

internal fun MediaItemEntity.contentFrom(previous: MediaItemEntity?): MediaItemEntity = copy(contentGeneration = previous
    ?.takeIf { it.sameContent(this) && (it.generationModified == generationModified || it.isFavorite != isFavorite) }
    ?.let { it.contentGeneration ?: it.generationModified }?.takeIf { it != generationModified })

private fun MediaItemEntity.sameContent(other: MediaItemEntity) = relativePath == other.relativePath &&
    dateTakenMillis == other.dateTakenMillis && displayName == other.displayName && mimeType == other.mimeType &&
    width == other.width && height == other.height && durationMillis == other.durationMillis &&
    dateAdded == other.dateAdded && size == other.size
