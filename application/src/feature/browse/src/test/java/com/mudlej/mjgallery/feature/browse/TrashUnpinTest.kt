package com.mudlej.mjgallery.feature.browse

import androidx.lifecycle.SavedStateHandle
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.mudlej.mjgallery.domain.diagnostics.OperationId
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaTile
import com.mudlej.mjgallery.library.MutationAction
import com.mudlej.mjgallery.library.MutationConsent
import com.mudlej.mjgallery.library.MutationCoordinator
import com.mudlej.mjgallery.library.MutationFailure
import com.mudlej.mjgallery.library.MutationItemResult
import com.mudlej.mjgallery.library.MutationItemStatus
import com.mudlej.mjgallery.library.MutationOperation
import com.mudlej.mjgallery.library.MutationPhase
import com.mudlej.mjgallery.library.MutationReason
import com.mudlej.mjgallery.library.MutationReview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TrashUnpinTest {
    companion object { init { System.setProperty("kotlinx.coroutines.fast.service.loader", "false") } }

    private val a = tile(1)
    private val b = tile(2)

    @Test fun `remove pin unpins the trashed items only after the trash completes`() {
        val coordinator = Coordinator()
        val saved = SavedStateHandle()
        val model = MediaMutationViewModel(coordinator, saved, ConfirmStore())
        try {
            model.review(MutationAction.TRASH, listOf(a, b), unpinChanged = true)
            model.confirm()
            coordinator.finish(MutationPhase.WAITING_CONSENT, a to MutationItemStatus.NOT_ATTEMPTED, b to MutationItemStatus.NOT_ATTEMPTED)
            assertNull(model.unpinRequest.value)
            coordinator.finish(MutationPhase.COMPLETE, a to MutationItemStatus.CHANGED, b to MutationItemStatus.CHANGED)
            assertEquals(MutationChangedItems(coordinator.id, listOf(a.key, b.key)), model.unpinRequest.value)
            model.unpinHandled(coordinator.id)
            assertNull(model.unpinRequest.value)
            assertNull(saved.get<String>("mutation.unpin.operation"))
            coordinator.finish(MutationPhase.COMPLETE, a to MutationItemStatus.CHANGED, b to MutationItemStatus.CHANGED)
            assertNull(model.unpinRequest.value)
        } finally { model.dismiss() }
    }

    @Test fun `only the items Android actually trashed lose their pins`() {
        val coordinator = Coordinator()
        val model = MediaMutationViewModel(coordinator, SavedStateHandle(), ConfirmStore())
        try {
            model.review(MutationAction.TRASH, listOf(a, b), unpinChanged = true)
            model.confirm()
            coordinator.finish(MutationPhase.PARTIAL, a to MutationItemStatus.CHANGED, b to MutationItemStatus.UNCHANGED)
            assertEquals(MutationChangedItems(coordinator.id, listOf(a.key)), model.unpinRequest.value)
        } finally { model.dismiss() }
    }

    @Test fun `refused consent keeps every pin`() {
        val coordinator = Coordinator()
        val saved = SavedStateHandle()
        val model = MediaMutationViewModel(coordinator, saved, ConfirmStore())
        try {
            model.review(MutationAction.TRASH, listOf(a), unpinChanged = true)
            model.confirm()
            coordinator.finish(MutationPhase.COMPLETE, a to MutationItemStatus.UNCHANGED)
            assertNull(model.unpinRequest.value)
            assertNull(saved.get<String>("mutation.unpin.operation"))
        } finally { model.dismiss() }
    }

    @Test fun `cancelling the trash review keeps every pin`() {
        val coordinator = Coordinator()
        val model = MediaMutationViewModel(coordinator, SavedStateHandle(), ConfirmStore())
        try {
            model.review(MutationAction.TRASH, listOf(a), unpinChanged = true)
            assertTrue(model.state.value is MediaMutationState.Review)
            model.dismiss()
            assertEquals(0, coordinator.accepts)
            coordinator.finish(MutationPhase.COMPLETE, a to MutationItemStatus.CHANGED)
            assertNull(model.unpinRequest.value)
        } finally { model.dismiss() }
    }

    @Test fun `keep pin never asks to unpin`() {
        val coordinator = Coordinator()
        val model = MediaMutationViewModel(coordinator, SavedStateHandle(), ConfirmStore())
        try {
            model.review(MutationAction.TRASH, listOf(a), unpinChanged = false)
            model.confirm()
            coordinator.finish(MutationPhase.COMPLETE, a to MutationItemStatus.CHANGED)
            assertNull(model.unpinRequest.value)
        } finally { model.dismiss() }
    }

    @Test fun `a trash refused because another change is busy keeps the pins`() {
        val coordinator = Coordinator()
        val model = MediaMutationViewModel(coordinator, SavedStateHandle(), ConfirmStore())
        try {
            model.review(MutationAction.TRASH, listOf(a), unpinChanged = false)
            model.confirm()
            model.review(MutationAction.TRASH, listOf(b), unpinChanged = true)
            assertEquals(1, coordinator.prepares)
            coordinator.finish(MutationPhase.COMPLETE, a to MutationItemStatus.CHANGED)
            assertNull(model.unpinRequest.value)
        } finally { model.dismiss() }
    }

    @Test fun `an operation restored after process death still unpins what it trashed`() {
        val coordinator = Coordinator()
        coordinator.finish(MutationPhase.COMPLETE, a to MutationItemStatus.CHANGED)
        val model = MediaMutationViewModel(coordinator, SavedStateHandle(mapOf(
            "mutation.operation" to coordinator.id.value,
            "mutation.unpin.operation" to coordinator.id.value,
        )), ConfirmStore())
        try {
            assertEquals(MutationChangedItems(coordinator.id, listOf(a.key)), model.unpinRequest.value)
        } finally { model.dismiss() }
    }

    @Test fun `remove pin in the guard reaches the trash and unpins once it is done`() {
        val pins = PinsRecorder()
        val guard = PinGuardViewModel(pins)
        val coordinator = Coordinator()
        val mutations = MediaMutationViewModel(coordinator, SavedStateHandle(), ConfirmStore())
        try {
            guard.items(listOf(a.key)) { removal -> mutations.review(MutationAction.TRASH, listOf(a), unpinChanged = removal != null) }
            guard.remove()
            assertTrue(pins.removed.isEmpty())
            mutations.confirm()
            coordinator.finish(MutationPhase.COMPLETE, a to MutationItemStatus.CHANGED)
            val changed = requireNotNull(mutations.unpinRequest.value)
            guard.removePins(PinRemoval.Items(changed.keys))
            mutations.unpinHandled(changed.operation)
            assertEquals(listOf(a.key), pins.removed)
        } finally { mutations.dismiss() }
    }

    private fun tile(id: Long): MediaTile {
        val key = requireNotNull(MediaKey.create("external_primary", MediaKind.IMAGE, id).getOrNull())
        return MediaTile(key, "$id.jpg", "image/jpeg", 20, 20, 0, 100, 100, 1, 100)
    }

    private class Coordinator : MutationCoordinator {
        val id = requireNotNull(OperationId.create("unpin-operation").getOrNull())
        val operation = MutableStateFlow<MutationOperation?>(null)
        var accepts = 0
        var prepares = 0

        fun finish(phase: MutationPhase, vararg items: Pair<MediaTile, MutationItemStatus>) {
            operation.value = MutationOperation(id, MutationAction.TRASH, phase, items.map { (tile, status) ->
                MutationItemResult(tile.key, tile.displayName, status,
                    if (status == MutationItemStatus.CHANGED) MutationReason.NONE else MutationReason.CANCELLED)
            })
        }

        override val observationFailure = MutableStateFlow<MutationFailure?>(null)
        override fun retryObservation() = Unit
        override suspend fun prepare(action: MutationAction, keys: List<MediaKey>): Either<MutationFailure, MutationReview> {
            prepares++
            val constructor = MutationReview::class.java.declaredConstructors.single { it.parameterCount == 5 }
            constructor.isAccessible = true
            val items = keys.map { MediaTile(it, "$it.jpg", "image/jpeg", 20, 20, 0, 100, 100, 1, 100) }
            return (constructor.newInstance(action, items, 1, emptyList<Any>(), emptyList<Any>()) as MutationReview).right()
        }
        override suspend fun accept(review: MutationReview): Either<MutationFailure, OperationId> {
            accepts++
            return id.right()
        }
        override fun observe(id: OperationId) = operation
        override fun pending() = flowOf(emptyList<MutationOperation>())
        override suspend fun claimConsent(id: OperationId): Either<MutationFailure, MutationConsent?> = MutationFailure.UNAVAILABLE.left()
        override fun start(scope: CoroutineScope) = Unit
        override fun deliverConsentResult(id: OperationId, batchId: Int, launchToken: String, approved: Boolean) = Unit
        override fun deliverLaunchFailure(id: OperationId, batchId: Int, launchToken: String) = Unit
        override suspend fun consentResult(id: OperationId, batchId: Int, launchToken: String, approved: Boolean) = Unit
        override suspend fun launchFailed(id: OperationId, batchId: Int, launchToken: String) = Unit
        override suspend fun checkAgain(id: OperationId) = Unit
        override suspend fun cancel(id: OperationId) = Unit
        override suspend fun acknowledge(id: OperationId) = Unit
        override suspend fun recover() = Unit
    }

    private class PinsRecorder : com.mudlej.mjgallery.library.Pins by NotUsedPins {
        val removed = mutableListOf<MediaKey>()
        override suspend fun pinnedAmong(keys: Collection<MediaKey>): Set<MediaKey> = keys.toSet()
        override suspend fun removeAllPins(keys: Collection<MediaKey>): Int { removed += keys; return keys.size }
    }

    private object NotUsedPins : com.mudlej.mjgallery.library.Pins by
        java.lang.reflect.Proxy.newProxyInstance(
            com.mudlej.mjgallery.library.Pins::class.java.classLoader,
            arrayOf(com.mudlej.mjgallery.library.Pins::class.java),
            java.lang.reflect.InvocationHandler { _, method, _ -> error("unexpected ${method.name}") },
        ) as com.mudlej.mjgallery.library.Pins
}
