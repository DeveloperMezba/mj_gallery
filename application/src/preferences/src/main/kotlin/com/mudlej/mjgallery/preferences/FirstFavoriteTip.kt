package com.mudlej.mjgallery.preferences

import kotlinx.coroutines.flow.first

suspend fun PreferenceStore.claimFirstFavoriteTip(): Boolean {
    val ready = state.first { it !is PreferenceLoadState.Loading } as? PreferenceLoadState.Ready ?: return false
    return !ready.preferences.firstFavoriteShown && recordFirstFavoriteShown().isRight()
}
