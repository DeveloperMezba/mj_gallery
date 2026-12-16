package com.mudlej.mjgallery.feature.memories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import arrow.core.Either
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.library.Favorites
import com.mudlej.mjgallery.library.LibraryCoordinator
import com.mudlej.mjgallery.library.LibraryState
import com.mudlej.mjgallery.library.MemoriesReader
import com.mudlej.mjgallery.library.MemoryProgressStore
import com.mudlej.mjgallery.library.RefreshTrigger
import com.mudlej.mjgallery.library.TimelineReaderFailure
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
internal class MemoriesViewModel(
    libraryStates: StateFlow<LibraryState>,
    private val reader: MemoriesReader,
    private val progress: MemoryProgressStore,
    private val retryLibrary: () -> Unit,
    private val requestRefresh: (RefreshTrigger) -> Unit,
    favoriteCovers: Flow<MemoryFavorites?> = flowOf(null),
) : ViewModel() {
    @Inject
    constructor(
        coordinator: LibraryCoordinator,
        reader: MemoriesReader,
        progress: MemoryProgressStore,
        favorites: Favorites,
    ) : this(
        coordinator.state,
        reader,
        progress,
        coordinator::retry,
        coordinator::requestRefresh,
        memoryFavoritesSummary(favorites.observeCount(), favorites.observeNewest(FAVORITE_COVERS)),
    )

    private val day = MutableStateFlow<MemoryDay?>(null)
    private val retries = MutableStateFlow(0L)
    private var shown: MemoriesScreenState = MemoriesScreenState.Opening
    private var purged: MemoryDay? = null

    val state: StateFlow<MemoriesScreenState> = combine(
        libraryStates.map { it.toAccess() }.distinctUntilChanged(),
        day.filterNotNull(),
        retries,
    ) { access, day, _ -> access to day }
        .transformLatest { (access, day) -> present(access, day) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), MemoriesScreenState.Opening)

    val favorites: StateFlow<MemoryFavorites?> = favoriteCovers.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    fun updateDay(today: LocalDate, zone: ZoneId) {
        day.value = MemoryDay(today, zone)
    }

    fun retry() {
        retries.value++
        retryLibrary()
    }

    fun permissionResult() = requestRefresh(RefreshTrigger.PERMISSION_RESULT)

    private suspend fun FlowCollector<MemoriesScreenState>.present(access: Access, day: MemoryDay) {
        when (access) {
            Access.BOOTSTRAPPING -> if (shown !is MemoriesScreenState.Ready) show(MemoriesScreenState.Loading)
            Access.DENIED -> show(MemoriesScreenState.PermissionRequired)
            Access.UNAVAILABLE -> show(MemoriesScreenState.Unavailable)
            Access.READY, Access.READY_REFRESH_FAILED -> {
                if (shown !is MemoriesScreenState.Ready && shown != MemoriesScreenState.Empty) show(MemoriesScreenState.Loading)
                if (purged != day && progress.purgeObsolete(day.today) is Either.Right) purged = day
                reader.observeCards(day.today, day.zone).collect { result ->
                    when (result) {
                        is Either.Right -> show(when {
                            result.value.isNotEmpty() -> MemoriesScreenState.Ready(day, result.value)
                            access == Access.READY_REFRESH_FAILED -> MemoriesScreenState.Unavailable
                            else -> MemoriesScreenState.Empty
                        })
                        is Either.Left -> if (!result.value.isTransient() && shown !is MemoriesScreenState.Ready) {
                            show(MemoriesScreenState.Unavailable)
                        }
                    }
                }
            }
        }
    }

    private suspend fun FlowCollector<MemoriesScreenState>.show(next: MemoriesScreenState) {
        shown = next
        emit(next)
    }

    private enum class Access { BOOTSTRAPPING, DENIED, UNAVAILABLE, READY, READY_REFRESH_FAILED }

    private fun LibraryState.toAccess(): Access = when (this) {
        LibraryState.Bootstrapping -> Access.BOOTSTRAPPING
        is LibraryState.Denied -> Access.DENIED
        is LibraryState.Unavailable -> Access.UNAVAILABLE
        is LibraryState.Ready -> when {
            scope.bothDenied -> Access.DENIED
            refreshFailed -> Access.READY_REFRESH_FAILED
            else -> Access.READY
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val FAVORITE_COVERS = 4
    }
}

internal fun memoryFavoritesSummary(counts: Flow<Int>, newest: Flow<List<MediaTile>>): Flow<MemoryFavorites?> =
    combine(counts, newest) { count, covers -> if (count > 0) MemoryFavorites(count, covers) else null }

internal fun TimelineReaderFailure.isTransient() =
    this == TimelineReaderFailure.NOT_READY || this == TimelineReaderFailure.STALE_GENERATION
