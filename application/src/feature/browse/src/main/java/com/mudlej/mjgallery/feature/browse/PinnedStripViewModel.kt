package com.mudlej.mjgallery.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
internal class PinnedStripViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    private val scope = MutableStateFlow<PinScope?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<MediaTile>> = scope.filterNotNull()
        .flatMapLatest { scope -> pins.observeStrip(scope).map { it.getOrNull().orEmpty() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun bind(scope: PinScope) {
        this.scope.value = scope
    }
}
