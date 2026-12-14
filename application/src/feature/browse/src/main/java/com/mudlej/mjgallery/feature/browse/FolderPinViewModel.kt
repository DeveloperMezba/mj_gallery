package com.mudlej.mjgallery.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.FolderId
import arrow.core.Either
import com.mudlej.mjgallery.library.FolderEntry
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.runningFold

@HiltViewModel
internal class FolderPinViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    fun pinnedFolders(parent: FolderId?): Flow<List<FolderEntry.Directory>> =
        pins.observePinnedFolders(parent).lastGood()

    fun shortcuts(): Flow<List<FolderEntry.Directory>> = pins.observeShortcuts().lastGood()

    fun identities(parent: FolderId?): Flow<List<FolderId>> = pins.observeFolderPinIdentities(parent).lastGood()

    fun shortcutIdentities(): Flow<List<FolderId>> = pins.observeShortcutIdentities().lastGood()

    private val writes = PinWrites(viewModelScope)
    val writeFailed: Flow<Unit> = writes.failed

    fun setPinned(folder: FolderId, pinned: Boolean) = writes.launch { if (pinned) pins.pinFolder(folder) else pins.unpinFolder(folder) }

    fun setShortcut(folder: FolderId, shortcut: Boolean) =
        writes.launch { if (shortcut) pins.addShortcut(folder) else pins.removeShortcut(folder) }
}

internal fun <E, T> Flow<Either<E, List<T>>>.lastGood(): Flow<List<T>> =
    runningFold(null as List<T>?) { previous, result -> result.getOrNull() ?: previous }.mapNotNull { it }
