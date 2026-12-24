package com.mudlej.mjgallery.feature.browse

import android.content.IntentSender
import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import arrow.core.Either
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.library.FAVORITE_REQUEST_LIMIT
import com.mudlej.mjgallery.library.Favorites
import com.mudlej.mjgallery.preferences.PreferenceStore
import com.mudlej.mjgallery.preferences.claimFirstFavoriteTip
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

typealias MediaFavoriteAction = (List<MediaKey>, Boolean, () -> Unit) -> Unit

internal enum class FavoriteMessage { FIRST_ADDED, FAILED }

internal class FavoriteConsent(val token: Long, val sender: IntentSender)

@HiltViewModel
class MediaFavoriteViewModel internal constructor(
    private val favorites: Favorites,
    private val claimFirstTip: suspend () -> Boolean,
) : ViewModel() {
    @Inject constructor(favorites: Favorites, preferences: PreferenceStore) :
        this(favorites, { preferences.claimFirstFavoriteTip() })

    private val mutableConsent = MutableStateFlow<FavoriteConsent?>(null)
    internal val consent = mutableConsent.asStateFlow()
    private val mutableMessages = Channel<FavoriteMessage>(Channel.BUFFERED)
    internal val messages: Flow<FavoriteMessage> = mutableMessages.receiveAsFlow()
    private val mutableFavoritesToOpen = MutableStateFlow(false)
    val favoritesToOpen = mutableFavoritesToOpen.asStateFlow()
    private var answer: CompletableDeferred<Boolean>? = null
    private var writing: Job? = null
    private var token = 0L
    private var launchedToken = 0L
    private var tipClaimed = false

    fun favorite(key: MediaKey): Flow<Boolean> = favorites.observeFavorite(key)

    fun set(keys: List<MediaKey>, favorite: Boolean, done: () -> Unit = {}) {
        if (writing?.isActive == true || keys.isEmpty()) return
        writing = viewModelScope.launch {
            for (batch in keys.distinct().chunked(FAVORITE_REQUEST_LIMIT)) {
                val sender = when (val request = favorites.request(batch, favorite)) {
                    is Either.Left -> { mutableMessages.trySend(FavoriteMessage.FAILED); return@launch }
                    is Either.Right -> request.value
                }
                if (sender != null) {
                    val reply = CompletableDeferred<Boolean>()
                    answer = reply
                    mutableConsent.value = FavoriteConsent(++token, sender)
                    val accepted = reply.await()
                    if (!accepted) return@launch
                }
                try {
                    favorites.applied(batch, favorite)
                } catch (_: SQLiteException) {
                    mutableMessages.trySend(FavoriteMessage.FAILED)
                    return@launch
                }
            }
            done()
            if (favorite && !tipClaimed) {
                tipClaimed = true
                if (claimFirstTip()) mutableMessages.trySend(FavoriteMessage.FIRST_ADDED)
            }
        }
    }

    internal fun takeConsent(token: Long): IntentSender? {
        val current = consent.value?.takeIf { it.token == token && launchedToken != token } ?: return null
        launchedToken = token
        return current.sender
    }

    internal fun consentResult(accepted: Boolean) {
        val reply = answer
        answer = null
        mutableConsent.value = null
        reply?.complete(accepted)
    }

    internal fun launchFailed() {
        mutableMessages.trySend(FavoriteMessage.FAILED)
        consentResult(false)
    }

    fun openFavorites() { mutableFavoritesToOpen.value = true }

    fun favoritesOpened() { mutableFavoritesToOpen.value = false }
}
