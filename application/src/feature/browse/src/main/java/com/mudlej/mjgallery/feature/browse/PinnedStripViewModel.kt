package com.mudlej.mjgallery.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import arrow.core.Either
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.domain.media.PinScope
import com.mudlej.mjgallery.library.Pins
import com.mudlej.mjgallery.library.TimelineReaderFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn

internal data class PinnedStripState(
    val scope: PinScope? = null,
    val loaded: Boolean = false,
    val items: List<MediaTile> = emptyList(),
    val failure: TimelineReaderFailure? = null,
    val current: Boolean = false,
)

internal fun reducePinnedStrip(state: PinnedStripState, result: Either<TimelineReaderFailure, List<MediaTile>>): PinnedStripState =
    when (result) {
        is Either.Left -> state.copy(loaded = true, failure = result.value, current = true)
        is Either.Right -> state.copy(loaded = true, items = result.value, failure = null, current = true)
    }

internal fun PinnedStripState.lacks(scope: PinScope?, key: MediaKey?): Boolean =
    key != null && this.scope == scope && loaded && items.none { it.key == key }

internal fun resumedPinnedStrip(last: PinnedStripState, scope: PinScope): PinnedStripState =
    if (last.scope == scope) last.copy(current = false) else PinnedStripState(scope = scope)

@HiltViewModel
internal class PinnedStripViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    private val scope = MutableStateFlow<PinScope?>(null)
    private var last = PinnedStripState()

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<PinnedStripState> = scope.filterNotNull().flatMapLatest { selected ->
        pins.observeStrip(selected).runningFold(resumedPinnedStrip(last, selected), ::reducePinnedStrip)
    }.onEach { last = it }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PinnedStripState())

    val items: StateFlow<List<MediaTile>> = state.map { it.items }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun bind(scope: PinScope) {
        this.scope.value = scope
    }
}
