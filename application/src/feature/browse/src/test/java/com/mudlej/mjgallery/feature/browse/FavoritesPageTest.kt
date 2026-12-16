package com.mudlej.mjgallery.feature.browse

import android.content.IntentSender
import androidx.lifecycle.SavedStateHandle
import androidx.paging.LoadState
import androidx.paging.PagingData
import arrow.core.Either
import arrow.core.left
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.library.Favorites
import com.mudlej.mjgallery.library.FavoritesPagingFailure
import com.mudlej.mjgallery.library.MutationFailure
import com.mudlej.mjgallery.library.TimelineReaderFailure
import com.mudlej.mjgallery.library.ViewerWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FavoritesPageTest {
    companion object {
        init {
            System.setProperty("kotlinx.coroutines.fast.service.loader", "false")
        }
    }

    @Test
    fun `a failure after the grid was placed restores the last viewport when the grid comes back`() {
        val model = FavoritesViewModel(FakeFavorites(), SavedStateHandle())
        val generation = model.presentation.value.generation
        val position = TimelinePosition(30, 30, key(30))

        model.placed(generation, returnedShown = false)
        model.updateAnchor(position, -40)
        model.terminalPlaced(generation)

        val shown = model.presentation.value
        assertFalse(shown.positioned)
        assertEquals(position, shown.anchor)
        assertEquals(-40, shown.pixelOffset)
    }

    @Test
    fun `retry reads the count again and restarts at the last viewport`() {
        val favorites = FakeFavorites()
        val model = FavoritesViewModel(favorites, SavedStateHandle())
        val generation = model.presentation.value.generation
        val position = TimelinePosition(12, 12, key(12))
        model.placed(generation, returnedShown = false)
        model.updateAnchor(position, -8)

        model.retry()

        val shown = model.presentation.value
        assertEquals(2, favorites.countReads)
        assertEquals(generation + 1, shown.generation)
        assertFalse(shown.positioned)
        assertEquals(position, shown.anchor)
        assertEquals(-8, shown.pixelOffset)
        assertEquals(listOf(null, position), favorites.pagedFrom)
    }

    @Test
    fun `a storage failure shows the error even before the count is known`() {
        val storage = LoadState.Error(FavoritesPagingFailure(TimelineReaderFailure.DATABASE_BUSY))
        val notReady = LoadState.Error(FavoritesPagingFailure(TimelineReaderFailure.NOT_READY))

        assertTrue(favoritesRefreshFailed(null, storage))
        assertTrue(favoritesRefreshFailed(null, LoadState.Error(IllegalStateException("closed"))))
        assertFalse(favoritesRefreshFailed(null, notReady))
        assertTrue(favoritesRefreshFailed(3, notReady))
        assertTrue(favoritesRefreshFailed(3, storage))
        assertFalse(favoritesRefreshFailed(0, storage))
        assertFalse(favoritesRefreshFailed(null, LoadState.Loading))
        assertFalse(favoritesRefreshFailed(3, LoadState.NotLoading(false)))
    }

    private fun key(id: Long) = requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull())

    private class FakeFavorites : Favorites {
        var countReads = 0
        val pagedFrom = mutableListOf<TimelinePosition?>()

        override fun observeCount(): Flow<Int> = flow {
            countReads++
            emit(5)
        }
        override fun observeNewest(limit: Int): Flow<List<MediaTile>> = emptyFlow()
        override fun observeFavorite(key: MediaKey): Flow<Boolean> = emptyFlow()
        override suspend fun favoritesAmong(keys: Collection<MediaKey>): Set<MediaKey> = emptySet()
        override fun observeChanges(): Flow<Unit> = emptyFlow()
        override fun paging(anchor: TimelinePosition?): Flow<PagingData<MediaTile>> {
            pagedFrom += anchor
            return flowOf(PagingData.empty())
        }
        override suspend fun window(anchor: TimelinePosition): Either<TimelineReaderFailure, ViewerWindow> =
            TimelineReaderFailure.NOT_READY.left()
        override suspend fun exact(key: MediaKey): Either<TimelineReaderFailure, MediaTile?> = TimelineReaderFailure.NOT_READY.left()
        override suspend fun request(keys: Collection<MediaKey>, favorite: Boolean): Either<MutationFailure, IntentSender> =
            MutationFailure.UNAVAILABLE.left()
        override suspend fun applied(keys: Collection<MediaKey>, favorite: Boolean) = Unit
    }
}
