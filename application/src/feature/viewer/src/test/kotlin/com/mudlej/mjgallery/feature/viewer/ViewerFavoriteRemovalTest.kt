package com.mudlej.mjgallery.feature.viewer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.SavedStateHandle
import arrow.core.Either
import arrow.core.right
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.MediaCollection
import com.mudlej.mjgallery.domain.media.MediaCollectionMembership
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.MediaViewingRequest
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.library.HiddenAlbumContent
import com.mudlej.mjgallery.library.HiddenContent
import com.mudlej.mjgallery.library.HiddenMedia
import com.mudlej.mjgallery.library.TimelineReaderFailure
import com.mudlej.mjgallery.library.ViewerReader
import com.mudlej.mjgallery.library.ViewerWindow
import com.mudlej.mjgallery.media.PreviewLoader
import com.mudlej.mjgallery.media.ViewerFrame
import com.mudlej.mjgallery.media.ViewerMediaFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewerFavoriteRemovalTest {
    private val newer = tile(1, 2_000)
    private val older = tile(2, 1_000)
    private val favorites = MediaCollectionMembership.Favorites

    @BeforeEach fun mainDispatcher() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterEach fun resetDispatcher() { Dispatchers.resetMain() }

    @Test
    fun `removing the shown favorite moves to the next one`() {
        val model = model(favorites)
        model.open(request(favorites, newer))

        model.favoriteRemoved(newer.key)

        assertEquals(older.key, model.state.value.request?.item?.key)
        assertFalse(model.state.value.exitRequested)
        model.close()
    }

    @Test
    fun `removing the last favorite closes the viewer`() {
        val model = model(favorites, window = { anchor -> if (anchor == newer.key) ViewerWindow(emptyList(), newer, emptyList(), 0, 1, 1) else null })
        model.open(request(favorites, newer))

        model.favoriteRemoved(newer.key)

        assertTrue(model.state.value.exitRequested)
        model.close()
    }

    @Test
    fun `a favorite removed outside Favorites or for another item keeps the viewer where it is`() {
        val timeline = model(MediaCollectionMembership.Timeline)
        timeline.open(request(MediaCollectionMembership.Timeline, newer))
        timeline.favoriteRemoved(newer.key)
        assertEquals(newer.key, timeline.state.value.request?.item?.key)
        assertFalse(timeline.state.value.exitRequested)
        timeline.close()

        val other = model(favorites)
        other.open(request(favorites, newer))
        other.favoriteRemoved(older.key)
        assertEquals(newer.key, other.state.value.request?.item?.key)
        assertFalse(other.state.value.exitRequested)
        other.close()
    }

    private fun model(
        membership: MediaCollectionMembership,
        window: (MediaKey) -> ViewerWindow? = { anchor ->
            if (anchor == newer.key) ViewerWindow(emptyList(), newer, listOf(older), 0, 2, 1) else null
        },
    ) = ViewerViewModel(SavedStateHandle(), Reader(membership, window), NoHidden,
        { error("No video in this test") }, { error("No animation in this test") }, Previews, { null })

    private fun request(membership: MediaCollectionMembership, item: MediaTile) =
        MediaViewingRequest(MediaCollection(membership), item)

    private fun tile(id: Long, instant: Long) = MediaTile(
        MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull()!!,
        "$id.jpg", "image/jpeg", 20, 30, 0, instant, instant, 1, 100,
    )

    private class Reader(
        private val membership: MediaCollectionMembership,
        private val window: (MediaKey) -> ViewerWindow?,
    ) : ViewerReader {
        override fun observe(collection: MediaCollection, anchor: TimelinePosition):
            Flow<Either<TimelineReaderFailure, ViewerWindow>> {
            check(collection.membership == membership)
            return window(anchor.key)?.let { flowOf(it.right()) } ?: flow { awaitCancellation() }
        }
    }

    private object NoHidden : HiddenMedia {
        override suspend fun hide(keys: Collection<MediaKey>): Int = error("Not hidden")
        override suspend fun unhide(keys: Collection<MediaKey>): Int = error("Not hidden")
        override suspend fun hideAlbum(album: AlbumId): Int = 0
        override suspend fun unhideAlbum(album: AlbumId): Int = 0
        override suspend fun prune(): Int = 0
        override fun observe(): Flow<Either<TimelineReaderFailure, HiddenContent>> = flowOf()
        override fun observeAlbum(album: AlbumId): Flow<Either<TimelineReaderFailure, HiddenAlbumContent>> = flowOf()
    }

    private object Previews : PreviewLoader {
        override fun cached(source: MediaTile, width: Int, height: Int): ViewerFrame? = null
        override suspend fun prepare(source: MediaTile, width: Int, height: Int): Either<ViewerMediaFailure, ViewerFrame> =
            awaitCancellation()
        override fun offerOpening(frame: ViewerFrame): String = error("Not browser admission")
        override fun takeOpening(id: String?, source: MediaTile): ViewerFrame? = null
        override fun discardOpening(id: String?) = Unit
        @Composable override fun Fit(frame: ViewerFrame, modifier: Modifier) = Unit
    }
}
