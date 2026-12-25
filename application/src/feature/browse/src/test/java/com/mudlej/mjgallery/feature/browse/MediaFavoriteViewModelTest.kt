package com.mudlej.mjgallery.feature.browse

import android.content.IntentSender
import android.database.sqlite.SQLiteException
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.TimelinePosition
import com.mudlej.mjgallery.library.FAVORITE_REQUEST_LIMIT
import com.mudlej.mjgallery.library.Favorites
import com.mudlej.mjgallery.library.MutationFailure
import com.mudlej.mjgallery.library.TimelineReaderFailure
import com.mudlej.mjgallery.library.ViewerWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MediaFavoriteViewModelTest {
    companion object {
        init {
            System.setProperty("kotlinx.coroutines.fast.service.loader", "false")
        }
    }

    @Test
    fun `a large selection asks once per batch of two thousand and applies each accepted batch`() {
        val favorites = FakeFavorites()
        val model = MediaFavoriteViewModel(favorites) { false }
        val keys = (1L..4_500L).map(::key)
        var done = 0

        model.set(keys, favorite = true) { done++ }
        repeat(3) {
            assertTrue(model.takeConsent(model.consent.value!!.token) != null)
            model.consentResult(true)
        }

        assertEquals(listOf(FAVORITE_REQUEST_LIMIT, FAVORITE_REQUEST_LIMIT, 500), favorites.requested.map { it.size })
        assertEquals(favorites.requested, favorites.applied.map { it.first })
        assertTrue(favorites.applied.all { it.second })
        assertEquals(keys.toSet(), favorites.applied.flatMap { it.first }.toSet())
        assertEquals(1, done)
        assertNull(model.consent.value)
    }

    @Test
    fun `a declined batch stops the write and leaves the selection`() {
        val favorites = FakeFavorites()
        val model = MediaFavoriteViewModel(favorites) { false }
        var done = 0

        model.set((1L..2_500L).map(::key), favorite = false) { done++ }
        model.takeConsent(model.consent.value!!.token)
        model.consentResult(false)

        assertEquals(1, favorites.requested.size)
        assertTrue(favorites.applied.isEmpty())
        assertEquals(0, done)
        assertNull(model.consent.value)
    }

    @Test
    fun `a consent is launched once even when it is read again`() {
        val model = MediaFavoriteViewModel(FakeFavorites()) { false }
        model.set(listOf(key(1)), favorite = true)
        val token = model.consent.value!!.token

        assertTrue(model.takeConsent(token) != null)
        assertNull(model.takeConsent(token))
        model.consentResult(true)
    }

    @Test
    fun `the first favorite is announced once, and removing never is`() = runBlocking {
        var claims = 0
        val model = MediaFavoriteViewModel(FakeFavorites()) { claims++ == 0 }
        val messages = mutableListOf<FavoriteMessage>()
        val collector = model.viewModelScope.launch { model.messages.collect { messages += it } }

        fun write(favorite: Boolean) {
            model.set(listOf(key(1)), favorite)
            model.takeConsent(model.consent.value!!.token)
            model.consentResult(true)
        }
        write(false)
        write(true)
        write(true)

        assertEquals(listOf(FavoriteMessage.FIRST_ADDED), messages)
        assertEquals(1, claims)
        collector.cancel()
    }

    @Test
    fun `a refused request or a failed local write reports a failure`() = runBlocking {
        val refusing = MediaFavoriteViewModel(FakeFavorites(refuse = true)) { true }
        val failing = MediaFavoriteViewModel(FakeFavorites(failApply = true)) { true }
        val messages = mutableListOf<FavoriteMessage>()
        val first = refusing.viewModelScope.launch { refusing.messages.collect { messages += it } }
        val second = failing.viewModelScope.launch { failing.messages.collect { messages += it } }
        var done = false

        refusing.set(listOf(key(1)), favorite = true) { done = true }
        failing.set(listOf(key(1)), favorite = true) { done = true }
        failing.takeConsent(failing.consent.value!!.token)
        failing.consentResult(true)

        assertEquals(listOf(FavoriteMessage.FAILED, FavoriteMessage.FAILED), messages)
        assertFalse(done)
        first.cancel()
        second.cancel()
    }

    @Test
    fun `View asks once to open Favorites`() {
        val model = MediaFavoriteViewModel(FakeFavorites()) { false }
        assertFalse(model.favoritesToOpen.value)
        model.openFavorites()
        assertTrue(model.favoritesToOpen.value)
        model.favoritesOpened()
        assertFalse(model.favoritesToOpen.value)
    }

    @Test
    fun `the selection offers add unless every item is already a favorite`() = runBlocking {
        val favorites = FakeFavorites(favorite = setOf(key(1)))
        val lookup = SelectionFavoriteViewModel(favorites)

        assertEquals(listOf(SelectionFavoriteLookup.Pending, SelectionFavoriteLookup.AllFavorite),
            lookup.lookup(setOf(key(1))).take(2).toList())
        assertEquals(listOf(SelectionFavoriteLookup.Pending, SelectionFavoriteLookup.Mixed),
            lookup.lookup(setOf(key(1), key(2))).take(2).toList())
        assertEquals(SelectionFavoriteLookup.Failed, SelectionFavoriteViewModel(FakeFavorites(failLookup = true))
            .lookup(setOf(key(1))).take(2).toList().last())
        assertEquals(SelectionFavoriteLookup.Pending, SelectionFavoriteViewModel(FakeFavorites(silent = true)).lookup(setOf(key(1))).first())
        assertEquals(true, SelectionFavoriteLookup.Mixed.adds())
        assertEquals(false, SelectionFavoriteLookup.AllFavorite.adds())
        assertNull(SelectionFavoriteLookup.Pending.adds())
        assertNull(SelectionFavoriteLookup.Failed.adds())
    }

    private fun key(id: Long) = requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull())

    @Test
    fun `the selection lookup follows a favorite swapped in another app that leaves the count unchanged`() = runBlocking {
        val favorites = FakeFavorites(favorite = setOf(key(1)))
        val seen = mutableListOf<SelectionFavoriteLookup>()
        val job = launch(Dispatchers.Unconfined) { SelectionFavoriteViewModel(favorites).lookup(setOf(key(1))).toList(seen) }
        favorites.favorite = setOf(key(2))
        favorites.changes.value++
        job.cancel()
        assertEquals(listOf(SelectionFavoriteLookup.Pending, SelectionFavoriteLookup.AllFavorite, SelectionFavoriteLookup.Mixed), seen)
    }

    private class FakeFavorites(
        var favorite: Set<MediaKey> = emptySet(),
        private val refuse: Boolean = false,
        private val failApply: Boolean = false,
        private val failLookup: Boolean = false,
        private val silent: Boolean = false,
    ) : Favorites {
        val requested = mutableListOf<List<MediaKey>>()
        val applied = mutableListOf<Pair<List<MediaKey>, Boolean>>()

        override fun observeCount(): Flow<Int> = if (silent) emptyFlow() else MutableStateFlow(favorite.size)
        override fun observeNewest(limit: Int): Flow<List<MediaTile>> = emptyFlow()
        val changes = MutableStateFlow(0)
        override fun observeChanges(): Flow<Unit> = if (silent) emptyFlow() else changes.map { }
        override fun observeFavorite(key: MediaKey): Flow<Boolean> = MutableStateFlow(key in favorite)
        override suspend fun favoritesAmong(keys: Collection<MediaKey>): Set<MediaKey> {
            if (failLookup) throw SQLiteException("busy")
            return keys.filterTo(HashSet()) { it in favorite }
        }
        override fun paging(anchor: TimelinePosition?): Flow<PagingData<MediaTile>> = emptyFlow()
        override suspend fun window(anchor: TimelinePosition): Either<TimelineReaderFailure, ViewerWindow> =
            TimelineReaderFailure.NOT_READY.left()
        override suspend fun exact(key: MediaKey): Either<TimelineReaderFailure, MediaTile?> = null.right()
        override suspend fun request(keys: Collection<MediaKey>, favorite: Boolean): Either<MutationFailure, IntentSender?> {
            if (refuse) return MutationFailure.UNAVAILABLE.left()
            requested += keys.toList()
            val unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").let { it.isAccessible = true; it.get(null) as sun.misc.Unsafe }
            return (unsafe.allocateInstance(IntentSender::class.java) as IntentSender).right()
        }
        override suspend fun applied(keys: Collection<MediaKey>, favorite: Boolean) {
            if (failApply) throw SQLiteException("busy")
            applied += keys.toList() to favorite
        }
    }
}
