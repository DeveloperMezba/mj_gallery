package com.mudlej.mjgallery.feature.browse

import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.PinnedChange
import com.mudlej.mjgallery.domain.media.ShareLock
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PinGuardAsk(val change: PinnedChange, val count: Int, val directory: Boolean)

@HiltViewModel
class PinGuardViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    private val askingState = MutableStateFlow<PinGuardAsk?>(null)
    val asking: StateFlow<PinGuardAsk?> = askingState.asStateFlow()

    private var pendingItems: List<MediaKey>? = null
    private var pendingAlbum: AlbumId? = null
    private var pendingProceed: (() -> Unit)? = null

    fun items(change: PinnedChange, keys: List<MediaKey>, proceed: () -> Unit) {
        viewModelScope.launch {
            val pinned = try {
                pins.pinnedAmong(keys)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                proceed()
                return@launch
            }
            if (pinned.isEmpty()) {
                proceed()
                return@launch
            }
            pendingItems = keys
            pendingAlbum = null
            pendingProceed = proceed
            askingState.value = PinGuardAsk(change, pinned.size, false)
        }
    }

    fun directory(change: PinnedChange, album: AlbumId, proceed: () -> Unit) {
        viewModelScope.launch {
            val pinned = try {
                pins.directoryPinned(album)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                proceed()
                return@launch
            }
            if (!pinned) {
                proceed()
                return@launch
            }
            pendingItems = null
            pendingAlbum = album
            pendingProceed = proceed
            askingState.value = PinGuardAsk(change, 1, true)
        }
    }

    fun lock(lock: ShareLock, proceed: () -> Unit) {
        when (lock) {
            is ShareLock.Items -> items(PinnedChange.LOCK, lock.keys, proceed)
            is ShareLock.Album -> directory(PinnedChange.LOCK, lock.album, proceed)
            is ShareLock.Folder -> directory(PinnedChange.LOCK,
                AlbumId(lock.folder.volumeName, lock.folder.relativePath), proceed)
        }
    }

    fun keep() {
        val proceed = pendingProceed
        clearPending()
        askingState.value = null
        proceed?.invoke()
    }

    fun remove() {
        val keys = pendingItems
        val album = pendingAlbum
        val proceed = pendingProceed
        clearPending()
        askingState.value = null
        viewModelScope.launch {
            try {
                if (keys != null) pins.removeAllPins(keys) else if (album != null) pins.removeDirectoryPins(album)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
            proceed?.invoke()
        }
    }

    fun dismiss() {
        clearPending()
        askingState.value = null
    }

    private fun clearPending() {
        pendingItems = null
        pendingAlbum = null
        pendingProceed = null
    }
}

@Composable
fun PinGuardDialog(model: PinGuardViewModel) {
    val ask by model.asking.collectAsState()
    val current = ask ?: return
    val number = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(current.count)
    val title = when {
        current.directory -> stringResource(R.string.browse_pin_guard_title_folder)
        current.count > 1 -> stringResource(R.string.browse_pin_guard_title_items)
        else -> stringResource(R.string.browse_pin_guard_title_item)
    }
    val message = when {
        current.change == PinnedChange.LOCK && current.directory ->
            stringResource(R.string.browse_pin_guard_lock_directory)
        current.change == PinnedChange.LOCK ->
            stringResource(R.string.browse_pin_guard_lock_items)
        current.directory -> stringResource(R.string.browse_pin_guard_directory)
        else -> pluralStringResource(R.plurals.browse_pin_guard_items, current.count, number)
    }
    val confirmLabel = if (current.change == PinnedChange.LOCK)
        stringResource(R.string.browse_pin_guard_remove_lock)
    else stringResource(R.string.browse_pin_guard_remove)
    AlertDialog(onDismissRequest = model::dismiss,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = model::remove, modifier = Modifier.testTag("pin-guard-remove")) {
            Text(confirmLabel)
        } },
        dismissButton = {
            if (current.change == PinnedChange.LOCK) {
                TextButton(onClick = model::dismiss, modifier = Modifier.testTag("pin-guard-cancel")) {
                    Text(stringResource(R.string.browse_share_cancel))
                }
            } else {
                Row {
                    TextButton(onClick = model::dismiss, modifier = Modifier.testTag("pin-guard-cancel")) {
                        Text(stringResource(R.string.browse_share_cancel))
                    }
                    TextButton(onClick = model::keep, modifier = Modifier.testTag("pin-guard-keep")) {
                        Text(stringResource(R.string.browse_pin_guard_keep))
                    }
                }
            }
        })
}
