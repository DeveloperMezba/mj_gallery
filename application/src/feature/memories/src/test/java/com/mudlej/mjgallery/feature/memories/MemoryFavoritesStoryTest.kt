package com.mudlej.mjgallery.feature.memories

import com.mudlej.mjgallery.library.TimelineReaderFailure
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import arrow.core.right
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.domain.memories.MemoryCohort
import com.mudlej.mjgallery.domain.memories.MemoryMilestone
import com.mudlej.mjgallery.domain.memories.MemoryMilestoneUnit
import com.mudlej.mjgallery.library.FavoritesStoryReader
import com.mudlej.mjgallery.library.MemoryStoryMembers
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MemoryFavoritesStoryTest {
    private val dispatcher = StandardTestDispatcher()
    private val scheduler get() = dispatcher.scheduler
    private val photos = (1L..3L).map { storyTile(it) }
    private val reader = FakeStoryReader()
    private val favorites = FakeFavoritesStory()
    private val store = FakeStoryStore(COHORT, TODAY)
    private val images = FakeStoryImages()
    private val owners = mutableListOf<ViewModelStore>()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() {
        owners.forEach { it.clear() }
        Dispatchers.resetMain()
    }

    @Test
    fun `a favorites launch round trips through the saved state and a cohort launch keeps its keys`() {
        val launch = MemoryStoryLaunch(MemoryStorySource.Favorites, TODAY, null, 0L, "handoff")
        val saved = SavedStateHandle(launch.savedState())
        assertEquals(MemoryStorySource.Favorites, saved.storySource())
        assertEquals(TODAY.toEpochDay(), saved.get<Long>(STORY_TODAY))
        assertEquals("handoff", saved.get<String>(STORY_HANDOFF))
        assertNull(saved.get<String>(STORY_COHORT))
        assertNull(launch.cohort)

        val resume = storyTile(7)
        val cohort = MemoryStoryLaunch(COHORT, TODAY, resume, 1_200L, null)
        assertEquals(MemoryStorySource.Cohort(COHORT), cohort.source)
        assertEquals(COHORT, cohort.cohort)
        assertEquals(
            setOf(STORY_COHORT, STORY_ZONE, STORY_TODAY, STORY_HANDOFF, STORY_PLAIN_DAY, STORY_RESUME_VOLUME, STORY_RESUME_KIND,
                STORY_RESUME_ID, STORY_RESUME_INSTANT, STORY_RESUME_ADDED, STORY_RESUME_POSITION),
            cohort.savedState().keys,
        )
        val restored = SavedStateHandle(cohort.savedState())
        assertEquals(MemoryStorySource.Cohort(COHORT), restored.storySource())
        assertEquals(StoryStart(TimelinePosition(resume.timelineInstant, resume.dateAdded, resume.key), 1_200L), restored.storyStart("memories.story.resume"))
        assertNull(SavedStateHandle(mapOf(STORY_TODAY to 1L)).storySource())
    }

    @Test
    fun `favorites play oldest first from the favorites reader with no progress seen marks or days`() {
        favorites.story.items.value = photos
        val model = open(handle())

        val first = model.state.value
        assertTrue(first.favorites)
        assertNull(first.cohort)
        assertFalse(first.closed)
        assertEquals(photos[0], first.item)
        assertEquals(0 to 3, first.ordinal to first.count)
        assertTrue(reader.cohorts.isEmpty())
        assertEquals(listOf<MemoryStoryMembers?>(null), favorites.story.requested.take(1))

        repeat(photos.size) {
            scheduler.advanceTimeBy(STORY_STILL_MILLIS)
            show(model)
        }
        val ended = model.state.value
        assertTrue(ended.ended)
        assertEquals(photos[2], ended.item)
        assertNull(ended.earlierDay)
        assertNull(ended.laterDay)
        model.previousDay()
        model.nextDay()
        assertNull(model.dayLaunch.value)
        model.hostStopped(false)
        model.close()
        scheduler.runCurrent()
        assertTrue(model.state.value.closed)
        assertTrue(reader.neighbourRequests.isEmpty())
        assertTrue(store.calls.isEmpty())
        assertTrue(store.seen.isEmpty())
    }

    @Test
    fun `the members stay fixed and an unfavorited item leaves like a removed one`() {
        favorites.story.items.value = photos
        val model = open(handle())
        scheduler.advanceTimeBy(STORY_STILL_MILLIS)
        show(model)
        assertEquals(photos[1], model.state.value.item)

        favorites.story.items.value = photos + storyTile(9)
        scheduler.runCurrent()
        assertEquals(1 to 3, model.state.value.ordinal to model.state.value.count)
        val opened = MemoryStoryMembers(photos.map { it.key })
        assertEquals(listOf(opened), favorites.story.requested.drop(1).distinct())

        favorites.story.items.value = listOf(photos[0], photos[2])
        scheduler.runCurrent()
        assertEquals(photos[1], model.state.value.item)
        assertTrue(model.state.value.removed)
        assertTrue(model.state.value.unavailable)
        favorites.story.items.value = emptyList()
        scheduler.runCurrent()
        assertTrue(model.state.value.closed)
        assertTrue(store.calls.isEmpty())
    }

    @Test
    fun `after process death the story reads the favorites again and resumes paused`() {
        favorites.story.items.value = photos
        val saved = handle()
        val model = open(saved)
        scheduler.advanceTimeBy(STORY_STILL_MILLIS)
        show(model)
        model.hostStopped(false)

        favorites.story.items.value = listOf(storyTile(0)) + photos
        val restored = open(SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) }))
        assertTrue(restored.state.value.favorites)
        assertEquals(photos[1], restored.state.value.item)
        assertFalse(restored.state.value.playing)
        assertEquals(2 to 4, restored.state.value.ordinal to restored.state.value.count)
        assertEquals(2, favorites.story.requested.count { it == null })
        assertTrue(store.calls.isEmpty())
    }

    @Test
    fun `a favorites story whose first read fails closes instead of showing a blank screen`() {
        favorites.story.items.value = photos
        favorites.story.failure.value = TimelineReaderFailure.DATABASE_BUSY
        val model = open(handle())
        assertTrue(model.state.value.closed)
        assertNull(model.state.value.item)
    }

    private fun open(saved: SavedStateHandle): MemoryStoryViewModel {
        val owner = ViewModelStore().also(owners::add)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MemoryStoryViewModel(
                saved, reader, store, { FakeStoryVideo() }, { FakeStoryAnimation() }, images, favorites,
            ) { scheduler.currentTime } as T
        }
        return ViewModelProvider(owner, factory)[MemoryStoryViewModel::class.java].also {
            it.hostStarted(1080, 2400)
            it.windowEntered()
            show(it)
        }
    }

    private fun handle() = SavedStateHandle(MemoryStoryLaunch(MemoryStorySource.Favorites, TODAY, null, 0L, null).savedState())

    private fun show(model: MemoryStoryViewModel) {
        scheduler.runCurrent()
        val state = model.state.value
        if (state.frame != null) state.item?.let { model.displayed(it.key) }
        scheduler.runCurrent()
    }

    private class FakeFavoritesStory : FavoritesStoryReader {
        val story = FakeStoryReader()

        override fun observeStory(anchor: TimelinePosition?, members: MemoryStoryMembers?) = story.observeStory(COHORT, anchor, members)

        override suspend fun first() = story.items.value.firstOrNull().right()
    }

    private companion object {
        val TODAY: LocalDate = LocalDate.of(2026, 11, 16)
        val COHORT = MemoryCohort(MemoryMilestone(MemoryMilestoneUnit.MONTHS, 3), TODAY.minusMonths(3).toEpochDay(), "UTC")
    }
}
