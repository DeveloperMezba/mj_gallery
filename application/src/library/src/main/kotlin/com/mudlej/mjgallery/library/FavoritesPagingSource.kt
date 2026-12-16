package com.mudlej.mjgallery.library

import android.database.sqlite.SQLiteException
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.library.db.AccessPhase
import com.mudlej.mjgallery.library.db.LibraryDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class FavoritesPagingSource(private val database: LibraryDatabase) : PagingSource<TimelinePosition, MediaTile>() {
    @Volatile private var revision: Long? = null

    override fun getRefreshKey(state: PagingState<TimelinePosition, MediaTile>): TimelinePosition? =
        state.anchorPosition?.let(state::closestItemToPosition)?.let { TimelinePosition(it.timelineInstant, it.dateAdded, it.key) }

    override suspend fun load(params: LoadParams<TimelinePosition>): LoadResult<TimelinePosition, MediaTile> = try {
        currentCoroutineContext().ensureActive()
        val timeline = database.timelineDao()
        val snapshot = timeline.presentationSnapshot()?.takeIf { it.phase == AccessPhase.READY }
        when {
            snapshot == null -> LoadResult.Error(FavoritesPagingFailure(TimelineReaderFailure.NOT_READY))
            snapshot.presentationRevision != (revision ?: snapshot.presentationRevision.also { revision = it }) -> LoadResult.Invalid()
            else -> {
                val page = page(FavoriteRows(database.favoritesDao(), snapshot.presentationRevision), params)
                if (timeline.presentationSnapshot() != snapshot) LoadResult.Invalid() else page
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: SQLiteException) {
        LoadResult.Error(FavoritesPagingFailure(failure.toTimelineReaderFailure() ?: throw failure))
    }

    private suspend fun page(rows: FavoriteRows, params: LoadParams<TimelinePosition>): LoadResult.Page<TimelinePosition, MediaTile> {
        val size = params.loadSize
        return when (params) {
            is LoadParams.Refresh -> {
                val key = params.key
                if (key == null) {
                    rows.start(size).let { it.toPage(before = false, after = it.size == size) }
                } else {
                    val before = rows.before(key, size / 2)
                    val after = rows.atOrAfter(key, size - before.size)
                    if (after.isEmpty()) rows.before(key, size).asReversed().let { it.toPage(it.size == size, false) }
                    else (before.asReversed() + after).toPage(before.size == size / 2, after.size == size - before.size)
                }
            }
            is LoadParams.Append -> rows.after(params.key, size).let { it.toPage(it.isNotEmpty(), it.size == size) }
            is LoadParams.Prepend -> rows.before(params.key, size).asReversed().let { it.toPage(it.size == size, it.isNotEmpty()) }
        }
    }

    private fun List<SortedRow>.toPage(before: Boolean, after: Boolean) = LoadResult.Page(
        data = map(SortedRow::media),
        prevKey = firstOrNull()?.position?.takeIf { before },
        nextKey = lastOrNull()?.position?.takeIf { after },
    )
}

class FavoritesPagingFailure(val failure: TimelineReaderFailure) : RuntimeException(failure.name)
