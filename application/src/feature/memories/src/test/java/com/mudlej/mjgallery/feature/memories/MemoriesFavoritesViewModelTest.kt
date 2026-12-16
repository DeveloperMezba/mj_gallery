package com.mudlej.mjgallery.feature.memories

import androidx.lifecycle.viewModelScope
import arrow.core.Either
import arrow.core.right
import com.mudlej.mjgallery.domain.media.MediaAccessScope
import com.mudlej.mjgallery.domain.media.MediaGrant
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.domain.memories.MemoryCohort
import com.mudlej.mjgallery.domain.memories.MemoryMilestone
import com.mudlej.mjgallery.domain.memories.MemoryMilestoneUnit
import com.mudlej.mjgallery.library.LibraryState
import com.mudlej.mjgallery.library.MemoriesReader
import com.mudlej.mjgallery.library.MemoryCard
import com.mudlej.mjgallery.library.MemoryNeighbourDays
import com.mudlej.mjgallery.library.MemoryProgressStore
import com.mudlej.mjgallery.library.MemoryStoryMembers
import com.mudlej.mjgallery.library.MemoryStoryWindow
import com.mudlej.mjgallery.library.TimelineReaderFailure
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoriesFavoritesViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val library = MutableStateFlow<LibraryState>(READY)
    private val reader = CardsReader()
    private val favorites = MutableStateFlow<MemoryFavorites?>(null)
    private var favoriteSubscriptions = 0
    private lateinit var model: MemoriesViewModel

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        model = MemoriesViewModel(library, reader, Progress(), {}, {},
            favorites.filterNotNull().onStart { favoriteSubscriptions++ })
    }

    @AfterEach
    fun tearDown() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `favorites are read only while the page is collected`() = runTest(dispatcher) {
        favorites.value = FAVORITES
        assertNull(model.favorites.value)
        assertEquals(0, favoriteSubscriptions)
        collect()
        assertEquals(FAVORITES, model.favorites.value)
        assertEquals(1, favoriteSubscriptions)
    }

    @Test
    fun `the first cohort frame does not wait for favorites`() = runTest(dispatcher) {
        collect()
        model.updateDay(TODAY, ZONE)
        reader.emit(listOf(CARD).right())
        assertEquals(MemoriesScreenState.Ready(MemoryDay(TODAY, ZONE), listOf(CARD)), model.state.value)
        assertNull(model.favorites.value)

        favorites.value = FAVORITES
        assertEquals(MemoriesScreenState.Ready(MemoryDay(TODAY, ZONE), listOf(CARD)), model.state.value)
        assertEquals(FAVORITES, model.favorites.value)
    }

    @Test
    fun `favorites sit beside cohorts or an empty page and leave the page states alone`() = runTest(dispatcher) {
        collect()
        favorites.value = FAVORITES
        model.updateDay(TODAY, ZONE)
        assertEquals(MemoriesScreenState.Loading, model.state.value)
        reader.emit(emptyList<MemoryCard>().right())
        assertEquals(MemoriesScreenState.Empty, model.state.value)
        assertEquals(FAVORITES, model.favorites.value)

        reader.emit(listOf(CARD).right())
        assertEquals(MemoriesScreenState.Ready(MemoryDay(TODAY, ZONE), listOf(CARD)), model.state.value)
        assertEquals(FAVORITES, model.favorites.value)

        library.value = LibraryState.Denied(DENIED)
        assertEquals(MemoriesScreenState.PermissionRequired, model.state.value)
    }

    @Test
    fun `no favorites means no card with or without cohorts`() = runTest(dispatcher) {
        collect()
        model.updateDay(TODAY, ZONE)
        reader.emit(listOf(CARD).right())
        assertNull(model.favorites.value)
        reader.emit(emptyList<MemoryCard>().right())
        assertEquals(MemoriesScreenState.Empty, model.state.value)
        assertNull(model.favorites.value)
    }

    @Test
    fun `the summary keeps only a positive count`() = runTest(dispatcher) {
        val counts = MutableStateFlow(0)
        val newest = MutableStateFlow(emptyList<com.mudlej.mjgallery.domain.media.MediaTile>())
        val summary = memoryFavoritesSummary(counts, newest)
        val seen = mutableListOf<MemoryFavorites?>()
        backgroundScope.launch(dispatcher) { summary.collect { seen += it } }
        assertEquals(listOf<MemoryFavorites?>(null), seen)
        counts.value = 2
        newest.value = FAVORITES.covers.take(2)
        assertEquals(MemoryFavorites(2, FAVORITES.covers.take(2)), seen.last())
        counts.value = 0
        assertNull(seen.last())
    }

    private fun TestScope.collect() {
        backgroundScope.launch(dispatcher) { model.state.collect { } }
        backgroundScope.launch(dispatcher) { model.favorites.collect { } }
    }

    private class CardsReader : MemoriesReader {
        private var current = MutableSharedFlow<Either<TimelineReaderFailure, List<MemoryCard>>>()

        suspend fun emit(result: Either<TimelineReaderFailure, List<MemoryCard>>) = current.emit(result)

        override fun observeCards(today: LocalDate, zone: ZoneId): Flow<Either<TimelineReaderFailure, List<MemoryCard>>> =
            MutableSharedFlow<Either<TimelineReaderFailure, List<MemoryCard>>>().also { current = it }

        override fun observeStory(
            cohort: MemoryCohort,
            anchor: TimelinePosition?,
            members: MemoryStoryMembers?,
        ): Flow<Either<TimelineReaderFailure, MemoryStoryWindow>> = emptyFlow()

        override suspend fun neighbourDays(cohort: MemoryCohort) = MemoryNeighbourDays(null, null).right()
    }

    private class Progress : MemoryProgressStore {
        override suspend fun saveResume(cohort: MemoryCohort, today: LocalDate, key: MediaKey, positionMillis: Long) = Unit.right()
        override suspend fun markCompleted(cohort: MemoryCohort, today: LocalDate) = Unit.right()
        override suspend fun markSeen(cohort: MemoryCohort, today: LocalDate, keys: Collection<MediaKey>) = Unit.right()
        override suspend fun clearResume(cohort: MemoryCohort) = Unit.right()
        override suspend fun purgeObsolete(today: LocalDate) = Unit.right()
    }

    private companion object {
        val TODAY: LocalDate = LocalDate.of(2026, 11, 16)
        val ZONE: ZoneId = ZoneId.of("America/Los_Angeles")
        val READY = LibraryState.Ready(MediaAccessScope(MediaGrant.FULL, MediaGrant.FULL), itemCount = 9, presentationRevision = 7)
        val DENIED = MediaAccessScope(MediaGrant.DENIED, MediaGrant.DENIED)
        val FAVORITES = MemoryFavorites(12, (1L..4L).map(::memoryTestTile))
        val CARD = MemoryCard(
            cohort = MemoryCohort(MemoryMilestone(MemoryMilestoneUnit.MONTHS, 3), TODAY.minusMonths(3).toEpochDay(), ZONE.id),
            count = 2,
            cover = memoryTestTile(3),
            start = memoryTestTile(3),
            seen = false,
            resume = null,
        )
    }
}
