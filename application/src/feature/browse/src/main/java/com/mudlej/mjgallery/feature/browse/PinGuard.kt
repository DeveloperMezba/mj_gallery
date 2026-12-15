package com.mudlej.mjgallery.feature.browse

import android.database.sqlite.SQLiteException
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.mudlej.mjgallery.design.MessageLength
import com.mudlej.mjgallery.design.show
import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.library.Pins
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.NumberFormat
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface PinRemoval {
    data class Items(val keys: List<MediaKey>) : PinRemoval {
        fun limitedTo(changed: Collection<MediaKey>): Items = changed.toHashSet().let { done -> Items(keys.filter { it in done }) }
    }
    data class Directory(val album: AlbumId) : PinRemoval
    data class Shortcut(val folder: FolderId) : PinRemoval
}

enum class AlbumMarks { PIN, FOLDER_PIN, PIN_AND_SHORTCUT, SHORTCUT }

sealed interface PinGuardAsk {
    data class Items(val count: Int) : PinGuardAsk
    data class Album(val marks: AlbumMarks) : PinGuardAsk
}

typealias PinGuardedAction = (removal: PinRemoval?) -> Unit

@HiltViewModel
class PinGuardViewModel @Inject constructor(private val pins: Pins) : ViewModel() {
    private val askingState = MutableStateFlow<PinGuardAsk?>(null)
    val asking: StateFlow<PinGuardAsk?> = askingState.asStateFlow()
    private val failures = Channel<Unit>(Channel.CONFLATED)
    internal val removalFailed: Flow<Unit> = failures.receiveAsFlow()

    private class Pending(val removal: PinRemoval, val proceed: PinGuardedAction)
    private var pending: Pending? = null
    private var checking = false

    fun items(keys: List<MediaKey>, proceed: PinGuardedAction) = guard(proceed) {
        val pinned = pins.pinnedAmong(keys)
        if (pinned.isEmpty()) null
        else PinGuardAsk.Items(pinned.size) to PinRemoval.Items(keys.filter { it in pinned })
    }

    fun album(album: AlbumId, proceed: PinGuardedAction) = guard(proceed) {
        if (!pins.directoryPinned(album)) return@guard null
        val folder = FolderId(album.volumeName, album.relativePath)
        val shortcut = pins.hasShortcut(folder)
        val folderPin = pins.folderPinned(folder)
        val albumPin = if (!shortcut && !folderPin) true else pins.albumPinned(album)
        when {
            !albumPin && !folderPin -> PinGuardAsk.Album(AlbumMarks.SHORTCUT) to PinRemoval.Shortcut(folder)
            shortcut -> PinGuardAsk.Album(AlbumMarks.PIN_AND_SHORTCUT) to PinRemoval.Directory(album)
            albumPin -> PinGuardAsk.Album(AlbumMarks.PIN) to PinRemoval.Directory(album)
            else -> PinGuardAsk.Album(AlbumMarks.FOLDER_PIN) to PinRemoval.Directory(album)
        }
    }

    fun keep() {
        take()?.proceed?.invoke(null)
    }

    fun remove() {
        val chosen = take() ?: return
        chosen.proceed(chosen.removal)
    }

    fun dismiss() {
        take()
    }

    fun removePins(removal: PinRemoval) {
        removePins(removal) {}
    }

    fun removePins(removal: PinRemoval, finished: () -> Unit) {
        if (removal is PinRemoval.Items && removal.keys.isEmpty()) return finished()
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    when (removal) {
                        is PinRemoval.Items -> pins.removeAllPins(removal.keys)
                        is PinRemoval.Directory -> pins.removeDirectoryPins(removal.album)
                        is PinRemoval.Shortcut -> pins.removeShortcut(removal.folder)
                    }
                }
            } catch (_: SQLiteException) {
                failures.trySend(Unit)
            }
            finished()
        }
    }

    private fun guard(proceed: PinGuardedAction, lookup: suspend () -> Pair<PinGuardAsk, PinRemoval>?) {
        if (checking || pending != null) return
        checking = true
        viewModelScope.launch {
            val found = try {
                lookup()
            } catch (_: SQLiteException) {
                null
            } finally {
                checking = false
            }
            if (found == null) {
                proceed(null)
                return@launch
            }
            pending = Pending(found.second, proceed)
            askingState.value = found.first
        }
    }

    private fun take(): Pending? {
        val taken = pending
        pending = null
        askingState.value = null
        return taken
    }
}

@Composable
fun UnpinAfterTrash(model: PinGuardViewModel, mutations: MediaMutationViewModel) {
    LaunchedEffect(model, mutations) {
        mutations.unpinRequest.filterNotNull().collect { changed ->
            model.removePins(PinRemoval.Items(changed.keys)) { mutations.unpinHandled(changed) }
        }
    }
}

@Composable
fun PinGuardDialog(model: PinGuardViewModel, snackbar: SnackbarHostState) {
    val failed = stringResource(R.string.browse_pin_guard_remove_failed)
    LaunchedEffect(model, snackbar, failed) { model.removalFailed.collect { snackbar.show(failed, MessageLength.MEDIUM) } }
    val ask by model.asking.collectAsState()
    val text = pinGuardText(ask ?: return)
    AlertDialog(onDismissRequest = model::dismiss,
        modifier = Modifier.semantics { testTagsAsResourceId = true },
        title = { Text(text.title) },
        text = { Text(text.message) },
        confirmButton = { TextButton(onClick = model::keep, modifier = Modifier.testTag("pin-guard-keep")) {
            Text(text.keep)
        } },
        dismissButton = {
            Row {
                TextButton(onClick = model::dismiss, modifier = Modifier.testTag("pin-guard-cancel")) {
                    Text(stringResource(R.string.browse_share_cancel))
                }
                TextButton(onClick = model::remove, modifier = Modifier.testTag("pin-guard-remove")) {
                    Text(text.remove)
                }
            }
        })
}

private data class PinGuardText(val title: String, val message: String, val keep: String, val remove: String)

@Composable
private fun pinGuardText(ask: PinGuardAsk): PinGuardText = when (ask) {
    is PinGuardAsk.Items -> {
        val number = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(ask.count)
        PinGuardText(
            stringResource(if (ask.count > 1) R.string.browse_pin_guard_title_items else R.string.browse_pin_guard_title_item),
            pluralStringResource(R.plurals.browse_pin_guard_items, ask.count, number),
            pluralStringResource(R.plurals.browse_pin_guard_keep, ask.count),
            pluralStringResource(R.plurals.browse_pin_guard_remove, ask.count),
        )
    }
    is PinGuardAsk.Album -> when (ask.marks) {
        AlbumMarks.PIN -> albumPinText(R.string.browse_pin_guard_album)
        AlbumMarks.FOLDER_PIN -> albumPinText(R.string.browse_pin_guard_album_folder)
        AlbumMarks.PIN_AND_SHORTCUT -> PinGuardText(
            stringResource(R.string.browse_pin_guard_title_album),
            stringResource(R.string.browse_pin_guard_album_and_shortcut),
            stringResource(R.string.browse_pin_guard_keep_both),
            stringResource(R.string.browse_pin_guard_remove_both),
        )
        AlbumMarks.SHORTCUT -> PinGuardText(
            stringResource(R.string.browse_pin_guard_title_album_shortcut),
            stringResource(R.string.browse_pin_guard_album_shortcut),
            stringResource(R.string.browse_pin_guard_keep_shortcut),
            stringResource(R.string.browse_pin_guard_remove_shortcut),
        )
    }
}

@Composable
private fun albumPinText(message: Int) = PinGuardText(
    stringResource(R.string.browse_pin_guard_title_album),
    stringResource(message),
    pluralStringResource(R.plurals.browse_pin_guard_keep, 1),
    pluralStringResource(R.plurals.browse_pin_guard_remove, 1),
)
