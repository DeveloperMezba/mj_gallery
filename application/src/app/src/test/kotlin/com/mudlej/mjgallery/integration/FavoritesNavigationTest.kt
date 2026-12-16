package com.mudlej.mjgallery.integration

import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.navigation.FavoritesRouteDescriptor
import com.mudlej.mjgallery.domain.navigation.RootDestination
import com.mudlej.mjgallery.navigation.AlbumKey
import com.mudlej.mjgallery.navigation.FavoritesKey
import com.mudlej.mjgallery.navigation.RootKey
import com.mudlej.mjgallery.navigation.SearchKey
import com.mudlej.mjgallery.navigation.toAppNavKey
import com.mudlej.mjgallery.navigation.toSecondaryRouteDescriptor
import com.mudlej.mjgallery.preferences.AppPreferences
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FavoritesNavigationTest {
    private val memories = RootKey(RootDestination.MEMORIES)
    private val timeline = RootKey(RootDestination.TIMELINE)
    private val album = AlbumKey(AlbumId("external_primary", "DCIM/Camera/"))

    @Test fun `favorites is pushed on Memories and after Search, and is kept across a cold start under Memories`() {
        val requests = mutableListOf<NavigationRequest>()
        NavigationTransitionOwner(listOf(memories)) { request, _ -> requests += request }.push(FavoritesKey)
        NavigationTransitionOwner(listOf(timeline, SearchKey)) { request, _ -> requests += request }.push(FavoritesKey)
        NavigationTransitionOwner(listOf(timeline)) { request, _ -> requests += request }.push(FavoritesKey)
        assertEquals(listOf(listOf(memories, FavoritesKey), listOf(timeline, SearchKey, FavoritesKey)), requests.map { it.stack })
        assertEquals(listOf(FavoritesRouteDescriptor), requests.first().savedRoutes)
        assertEquals(emptyList<Any>(), requests.last().savedRoutes)
        assertEquals(FavoritesKey, FavoritesKey.toSecondaryRouteDescriptor()?.toAppNavKey())
        val stored = AppPreferences(selectedRoot = RootDestination.MEMORIES, secondaryRoutes = listOf(FavoritesRouteDescriptor))
        assertEquals(listOf(memories, FavoritesKey), stored.restoredNavigationKeys())
    }

    @Test fun `View opens Favorites on top where it may, and under Memories everywhere else`() {
        assertEquals(listOf(memories, FavoritesKey), favoritesStack(listOf(memories)))
        assertEquals(listOf(timeline, SearchKey, FavoritesKey), favoritesStack(listOf(timeline, SearchKey)))
        assertEquals(listOf(memories, FavoritesKey), favoritesStack(listOf(timeline)))
        assertEquals(listOf(memories, FavoritesKey), favoritesStack(listOf(RootKey(RootDestination.ALBUMS), album)))
        assertEquals(listOf(timeline, SearchKey, FavoritesKey), favoritesStack(listOf(timeline, SearchKey, FavoritesKey)))
    }

    @Test fun `opening Favorites from a page it cannot follow replaces the stack`() {
        val requests = mutableListOf<NavigationRequest>()
        NavigationTransitionOwner(listOf(RootKey(RootDestination.ALBUMS), album)) { request, _ -> requests += request }
            .openFavorites()
        NavigationTransitionOwner(listOf(memories)) { request, _ -> requests += request }.openFavorites()
        assertEquals(listOf(listOf(memories, FavoritesKey), listOf(memories, FavoritesKey)), requests.map { it.stack })
    }
}
