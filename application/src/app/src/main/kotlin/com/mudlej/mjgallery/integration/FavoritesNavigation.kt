package com.mudlej.mjgallery.integration

import com.mudlej.mjgallery.domain.navigation.RootDestination
import com.mudlej.mjgallery.navigation.AppNavKey
import com.mudlej.mjgallery.navigation.FavoritesKey
import com.mudlej.mjgallery.navigation.RootKey

internal fun favoritesStack(shown: List<AppNavKey>): List<AppNavKey> = when {
    shown.lastOrNull() == FavoritesKey -> shown
    runCatching { NavigationRequest(shown + FavoritesKey) }.isSuccess -> shown + FavoritesKey
    else -> listOf(RootKey(RootDestination.MEMORIES), FavoritesKey)
}

internal fun NavigationTransitionOwner.openFavorites() {
    val shown = state.shown
    val stack = favoritesStack(shown)
    if (stack == shown + FavoritesKey) push(FavoritesKey) else replace(stack)
}
