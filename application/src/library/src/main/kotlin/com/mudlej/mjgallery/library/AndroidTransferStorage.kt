package com.mudlej.mjgallery.library

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.content.IntentSender
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import arrow.core.Either
import com.mudlej.mjgallery.domain.media.FolderId
import com.mudlej.mjgallery.domain.media.MediaKey
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.MediaGrant
import com.mudlej.mjgallery.library.db.LibraryDatabase
import com.mudlej.mjgallery.library.db.TransferItemEntity
import com.mudlej.mjgallery.diagnostics.*
import com.mudlej.mjgallery.domain.diagnostics.DiagnosticId
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class AndroidTransferStorage @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authority: MutationAuthority,
    private val media: MediaStoreGateway,
    private val mounts: MountedVolumeGateway,
    private val permissions: MediaPermissionGateway,
    private val gates: VolumeGateRegistry,
    private val database: LibraryDatabase,
    @LibraryIo private val io: CoroutineDispatcher,
    private val diagnostics: DiagnosticSink,
) : TransferStorage {
    private val resolver get() = context.contentResolver
    private val exact = ExactMediaAccess(authority, media, mounts, permissions, gates, database)
    private val placement = PendingPlacement(context)
    private val pins = RoomPins(database)

    override suspend fun source(key: MediaKey): Either<TransferFailure, MutationSource> = exact.source(key).mapLeft { it.transfer() }
    override suspend fun volumes() = exact.volumes()
    override suspend fun writable(folder: FolderId, kinds: Set<MediaKind>): Boolean = placement.writable(folder, kinds, volumes())

    override suspend fun create(item: TransferItemEntity, folder: FolderId) = call {
        gates.withVolume(folder.volumeName) {
            if (!writable(folder, setOf(MediaKind.valueOf(item.kind)))) return@withVolume left(TransferFailure.DESTINATION)
            val found = findStaging(item, folder)
            if (found is Either.Left) return@withVolume found
            (found as Either.Right).value?.let {
                placement.place(Uri.parse(it.uri), folder, item.stagingPrefix())
                return@withVolume Either.Right(it)
            }
            val version = fence(folder.volumeName)?.opaqueVersion ?: return@withVolume left(TransferFailure.UNAVAILABLE)
            val uri = placement.allocate(folder.volumeName, MediaKind.valueOf(item.kind), item.stagingName(), item.mimeType,
                item.captureTime) ?: return@withVolume left(TransferFailure.IO)
            val output = TransferOutput(key(uri, folder.volumeName, item.kind), uri.toString(), version)
            placement.place(uri, folder, item.stagingPrefix())
            Either.Right(output)
        }
    }

    override suspend fun findStaging(item: TransferItemEntity, folder: FolderId) = call {
        val version = fence(folder.volumeName)?.opaqueVersion ?: return@call left(TransferFailure.UNAVAILABLE)
        when (val found = placement.find(folder, MediaKind.valueOf(item.kind), item.stagingPrefix())) {
            null -> left(TransferFailure.UNAVAILABLE)
            is Either.Left -> left(TransferFailure.VERIFY)
            is Either.Right -> Either.Right(found.value?.let { TransferOutput(key(it, folder.volumeName, item.kind), it.toString(), version) })
        }
    }

    override suspend fun copy(item: TransferItemEntity, output: TransferOutput, stop: suspend () -> Boolean) = call {
        val source = source(item.key()).getOrNull()?.takeIf(item::sameSource) ?: return@call left(TransferFailure.CHANGED)
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        original(item.key().shareUri()) { input ->
            resolver.openFileDescriptor(Uri.parse(output.uri), "wt")?.use { descriptor ->
                FileOutputStream(descriptor.fileDescriptor).use { target ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        if (stop()) return@call left(TransferFailure.CANCELLED)
                        val read = input.read(buffer)
                        if (read < 0) break
                        target.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        count += read
                    }
                    target.flush()
                    target.fd.sync()
                }
            } ?: return@call left(TransferFailure.IO)
        }
        val after = source(item.key()).getOrNull()?.takeIf(item::sameSource) ?: return@call left(TransferFailure.CHANGED)
        val expected = TransferDigest(count, digest.digest().hex())
        if (after.row.generationModified != source.row.generationModified || after.row.size != source.row.size) {
            if (hash(item.key().shareUri(), stop) != expected) return@call left(TransferFailure.CHANGED)
        } else if (count != source.row.size) return@call left(TransferFailure.CHANGED)
        if (hash(Uri.parse(output.uri), stop) != expected) return@call left(TransferFailure.VERIFY)
        Either.Right(expected)
    }

    override suspend fun readOutput(item: TransferItemEntity, folder: FolderId) = call {
        val uri = item.outputUri?.let(Uri::parse) ?: return@call left(TransferFailure.VERIFY)
        stable(key(uri, folder.volumeName, item.kind), item.outputVersion ?: "")
    }

    override suspend fun checkOutput(item: TransferItemEntity, folder: FolderId) = call {
        val uri = item.outputUri?.let(Uri::parse) ?: return@call left(TransferFailure.VERIFY)
        val expected = item.digest ?: return@call left(TransferFailure.VERIFY)
        repeat(3) {
            val row = stable(key(uri, folder.volumeName, item.kind), item.outputVersion ?: "").getOrNull()
                ?: return@call left(TransferFailure.UNAVAILABLE)
            if (row.isTrashed || row.relativePath != folder.relativePath) return@call left(TransferFailure.VERIFY)
            if (hash(uri) != TransferDigest(item.bytes, expected)) return@call left(TransferFailure.VERIFY)
            val after = stable(key(uri, folder.volumeName, item.kind), item.outputVersion ?: "").getOrNull()
                ?: return@call left(TransferFailure.UNAVAILABLE)
            if (after == row) return@call Either.Right(after)
        }
        left(TransferFailure.UNAVAILABLE)
    }

    override suspend fun publish(item: TransferItemEntity, folder: FolderId) = call {
        val checked = checkOutput(item, folder)
        if (checked is Either.Left) return@call checked
        val favorite = when (val read = movedFavorite(item)) {
            is Either.Left -> return@call read
            is Either.Right -> read.value
        }
        val published = gates.withVolume(folder.volumeName) {
            val uri = Uri.parse(item.outputUri!!)
            val before = stable(key(uri, folder.volumeName, item.kind), item.outputVersion!!).getOrNull()
                ?: return@withVolume left(TransferFailure.UNAVAILABLE)
            if (before.isPending) {
                if (!ownedPending(uri, item)) return@withVolume left(TransferFailure.VERIFY)
                resolver.update(if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) MediaStore.setIncludePending(uri) else uri, ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, uniqueTransferName(resolver, folder, item.sourceName, item.outputId,
                        placement.directory(folder)))
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                    item.captureTime?.let { put(MediaStore.MediaColumns.DATE_TAKEN, it) }
                    if (favorite) put(MediaStore.MediaColumns.IS_FAVORITE, 1)
                }, null, null)
            }
            val row = stable(key(uri, folder.volumeName, item.kind), item.outputVersion!!).getOrNull()
                ?: return@withVolume left(TransferFailure.UNAVAILABLE)
            if (row.isPending || row.isTrashed || row.relativePath != folder.relativePath || row.size != item.bytes) {
                return@withVolume left(TransferFailure.VERIFY)
            }
            carrySourceDate(item, uri, folder.volumeName)
            Either.Right(row)
        }
        if (published is Either.Left) return@call published
        projectEventually(key(Uri.parse(item.outputUri!!), folder.volumeName, item.kind), item.outputVersion!!) {
            it != null && !it.isPending && !it.isTrashed && it.relativePath == folder.relativePath && it.size == item.bytes
        }.map { checkNotNull(it) }
    }

    override suspend fun move(item: TransferItemEntity, folder: FolderId) = call(permissionFailure = TransferFailure.CONSENT) {
        val result = gates.withVolume(item.sourceVolume) {
            val row = stable(item.key(), item.sourceVersion).getOrNull() ?: return@withVolume left(TransferFailure.UNAVAILABLE)
            if (!item.sameIdentity(row) || row.relativePath != item.sourcePath || row.isTrashed || row.isPending) {
                return@withVolume left(TransferFailure.CHANGED)
            }
            if (!writable(folder, setOf(MediaKind.valueOf(item.kind)))) return@withVolume left(TransferFailure.DESTINATION)
            placement.relocate(item.key().shareUri(), folder, item.sourceName)
            moved(item, folder)
        }
        if (result is Either.Left) return@call result
        projectMoved(item, folder)
    }

    override suspend fun checkMoved(item: TransferItemEntity, folder: FolderId) = call {
        val result = gates.withVolume(item.sourceVolume) { moved(item, folder) }
        if (result is Either.Left) return@call result
        projectMoved(item, folder)
    }
    private suspend fun projectMoved(item: TransferItemEntity, folder: FolderId): Either<TransferFailure, StagedMedia> {
        val carry = PinCarry(item.pinSource(), PinMediaIdentity(item.key(), item.sourceDateAdded, folder.relativePath))
        return projectEventually(item.key(), item.sourceVersion, carry = carry) {
            it != null && item.sameIdentity(it) && it.relativePath == folder.relativePath && !it.isPending && !it.isTrashed
        }.map { checkNotNull(it) }
    }
    private suspend fun moved(item: TransferItemEntity, folder: FolderId): Either<TransferFailure, StagedMedia> {
        val row = stable(item.key(), item.sourceVersion).getOrNull() ?: return left(TransferFailure.UNAVAILABLE)
        if (!item.sameIdentity(row) || row.relativePath != folder.relativePath || row.isPending || row.isTrashed) return left(TransferFailure.VERIFY)
        return Either.Right(row)
    }

    override suspend fun removeSource(item: TransferItemEntity, folder: FolderId) = call(permissionFailure = TransferFailure.CONSENT) {
        val result = gates.withVolume(item.sourceVolume) {
            val row = stable(item.key(), item.sourceVersion).getOrNull() ?: return@withVolume left(TransferFailure.CHANGED)
            if (!item.sameIdentity(row) || row.generationModified != item.sourceGeneration || row.relativePath != item.sourcePath) {
                return@withVolume left(TransferFailure.CHANGED)
            }
            val output = readOutput(item, folder).getOrNull()
            if (output == null || output.isPending || output.isTrashed || output.size != item.bytes ||
                output.relativePath != folder.relativePath || output.displayName != item.outputName) {
                return@withVolume left(TransferFailure.VERIFY)
            }
            val destination = Uri.parse(item.outputUri!!)
            if (row.isFavorite != output.isFavorite && resolver.update(destination,
                    ContentValues().apply { put(MediaStore.MediaColumns.IS_FAVORITE, if (row.isFavorite) 1 else 0) }, null, null) != 1) {
                return@withVolume left(TransferFailure.VERIFY)
            }
            database.applyFavorites(mediaStoreFavorites(resolver), listOf(persistedMediaKey(folder.volumeName, MediaKind.valueOf(item.kind),
                ContentUris.parseId(destination))), row.isFavorite)
            resolver.delete(item.key().shareUri(), null, null)
            removed(item).map { output }
        }
        if (result is Either.Left) return@call Either.Left(result.value)
        val output = (result as Either.Right).value
        projectRemoved(item, PinCarry(item.pinSource(), PinMediaIdentity(key(Uri.parse(item.outputUri!!), folder.volumeName, item.kind),
            output.dateAdded, folder.relativePath)))
    }
    override suspend fun verifyRemoval(item: TransferItemEntity, folder: FolderId) = call {
        if (!fullAccess(MediaKind.valueOf(item.kind))) return@call left(TransferFailure.UNAVAILABLE)
        if (checkOutput(item, folder) is Either.Left) return@call left(TransferFailure.VERIFY)
        val before = source(item.key()).getOrNull()?.takeIf(item::sameSource) ?: return@call left(TransferFailure.CHANGED)
        if (hash(item.key().shareUri()) != TransferDigest(item.bytes, item.digest ?: "")) return@call left(TransferFailure.CHANGED)
        val after = source(item.key()).getOrNull()?.takeIf(item::sameSource) ?: return@call left(TransferFailure.CHANGED)
        if (after.row.generationModified != before.row.generationModified) return@call left(TransferFailure.CHANGED)
        Either.Right(after.row.generationModified)
    }
    override suspend fun checkRemoved(item: TransferItemEntity) = call {
        val result = gates.withVolume(item.sourceVolume) { removed(item) }
        if (result is Either.Left) return@call result
        val carry = removalCarry(item)
        if (carry is Either.Left) return@call carry
        projectRemoved(item, (carry as Either.Right).value)
    }
    private suspend fun projectRemoved(item: TransferItemEntity, carry: PinCarry?): Either<TransferFailure, Unit> =
        projectEventually(item.key(), item.sourceVersion, TransferFailure.COPIED_ONLY, carry) {
            it == null && fullAccess(MediaKind.valueOf(item.kind))
        }.map { Unit }
    private suspend fun removalCarry(item: TransferItemEntity): Either<TransferFailure, PinCarry?> {
        val uri = item.outputUri?.let(Uri::parse) ?: return Either.Right(null)
        val output = key(uri, MediaStore.getVolumeName(uri), item.kind)
        val read = stable(output, item.outputVersion ?: "")
        if (read is Either.Left) return read
        val row = (read as Either.Right).value?.takeIf { !it.isPending && !it.isTrashed } ?: return Either.Right(null)
        return Either.Right(PinCarry(item.pinSource(), PinMediaIdentity(output, row.dateAdded, row.relativePath ?: return Either.Right(null))))
    }

    private inner class PinCarry(val source: PinMediaIdentity, val destination: PinMediaIdentity) {
        fun companion() = ProjectionCompanion { pins.carryMovePins(source, destination) }
        suspend fun alone() = try {
            pins.carryMovePins(source, destination)
        } catch (_: SQLiteException) {
            diagnostics.recordStorageFailure()
        }
    }
    private fun TransferItemEntity.pinSource() = PinMediaIdentity(key(), sourceDateAdded, sourcePath)
    private suspend fun removed(item: TransferItemEntity): Either<TransferFailure, Unit> {
        if (item.sourceVolume !in volumes() || !fullAccess(MediaKind.valueOf(item.kind))) return left(TransferFailure.UNAVAILABLE)
        val result = stable(item.key(), item.sourceVersion)
        if (result is Either.Left) return result
        if ((result as Either.Right).value != null) return left(TransferFailure.COPIED_ONLY)
        return Either.Right(Unit)
    }

    override suspend fun discardPending(item: TransferItemEntity) = call {
        val uri = item.outputUri?.let(Uri::parse) ?: return@call Either.Right(Unit)
        val volume = MediaStore.getVolumeName(uri)
        gates.withVolume(volume) {
            if (volume !in volumes() || fence(volume)?.opaqueVersion != item.outputVersion) return@withVolume left(TransferFailure.UNAVAILABLE)
            val before = media.queryExact(key(uri, volume, item.kind))
            if (before is Either.Left) return@withVolume left(TransferFailure.UNAVAILABLE)
            if ((before as Either.Right).value == null) return@withVolume Either.Right(Unit)
            if (!ownedPending(uri, item)) return@withVolume left(TransferFailure.VERIFY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                resolver.delete(uri, Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
                })
            } else {
                resolver.delete(MediaStore.setIncludePending(uri), null, null)
            }
            val result = media.queryExact(key(uri, MediaStore.getVolumeName(uri), item.kind))
            if (result is Either.Right && result.value == null) Either.Right(Unit) else left(TransferFailure.UNAVAILABLE)
        }
    }

    override suspend fun consent(items: List<TransferItemEntity>): Either<TransferFailure, IntentSender?> = call(permissionFailure = TransferFailure.CONSENT) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                return@call left(TransferFailure.CONSENT)
            }
            return@call Either.Right(null)
        }
        require(items.size in 1..2000)
        val request = MediaStore.createWriteRequest(resolver, items.map { it.key().shareUri() })
        Either.Right(request.intentSender)
    }

    private suspend fun stable(key: MediaKey, version: String): Either<TransferFailure, StagedMedia?> =
        exact.stable(key, version).mapLeft { it.transfer() }

    private suspend fun projectEventually(key: MediaKey, version: String,
        mismatch: TransferFailure = TransferFailure.VERIFY, carry: PinCarry? = null,
        matches: (StagedMedia?) -> Boolean): Either<TransferFailure, StagedMedia?> =
        exact.projectEventually(key, version, carry?.companion(), matches)
            .onLeft { if (it != ExactFailure.MISMATCH) carry?.alone() }
            .mapLeft { if (it == ExactFailure.MISMATCH) mismatch else it.transfer() }

    private suspend fun carrySourceDate(item: TransferItemEntity, output: Uri, volume: String) = try {
        copySourceDate(item, output, volume)
    } catch (_: SecurityException) {
    } catch (_: IllegalArgumentException) {
    } catch (_: SQLiteException) {
    }

    private suspend fun copySourceDate(item: TransferItemEntity, output: Uri, volume: String) {
        if (item.kind != MediaKind.IMAGE.name) return
        val dates = database.captureDateDao()
        val source = dates.find(item.sourceVolume, MediaKind.IMAGE, item.sourceId) ?: return
        if (!source.matches(modifiedSeconds(item.key().shareUri()) ?: return, item.bytes)) return
        val modified = modifiedSeconds(output) ?: return
        dates.upsert(listOf(source.copy(volumeName = volume, mediaStoreId = ContentUris.parseId(output), dateModifiedSeconds = modified)))
    }

    private fun modifiedSeconds(uri: Uri): Long? = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DATE_MODIFIED), null, null, null)
        ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }

    private suspend fun movedFavorite(item: TransferItemEntity): Either<TransferFailure, Boolean> {
        if (database.transferDao().operation()?.takeIf { it.id == item.operationId }?.kind != TransferKind.MOVE.name) return Either.Right(false)
        return media.queryExact(item.key()).fold({ left(TransferFailure.UNAVAILABLE) }, { Either.Right(it?.isFavorite == true) })
    }

    private suspend fun fence(volume: String) = exact.fence(volume)
    private fun fullAccess(kind: MediaKind): Boolean = permissions.currentScope().let {
        (if (kind == MediaKind.IMAGE) it.images else it.videos) == MediaGrant.FULL
    }
    private fun key(uri: Uri, volume: String, kind: String) = MediaKey.create(volume, MediaKind.valueOf(kind), ContentUris.parseId(uri)).getOrNull()!!

    private fun ownedPending(uri: Uri, item: TransferItemEntity) = placement.ownedPending(uri, item.stagingPrefix())

    private inline fun <T> original(uri: Uri, block: (InputStream) -> T): T = resolver.readOriginal(uri, block)
    private suspend fun hash(uri: Uri, stop: suspend () -> Boolean = { false }): TransferDigest = original(uri) { input ->
        val (count, hash) = digestStream(input, stop)
        TransferDigest(count, hash)
    }
    private fun left(reason: TransferFailure) = Either.Left(reason)
    private fun externalFailure(reason: TransferFailure, code: DiagnosticExternalFailureCode): Either.Left<TransferFailure> {
        diagnostics.record(DiagnosticEvent.ExternalFailure(DiagnosticComponent.MEDIA_STORE, code,
            DiagnosticSeverity.WARNING, DiagnosticId.create(java.util.UUID.randomUUID().toString()).getOrNull()!!))
        return left(reason)
    }
    private suspend inline fun <T> call(permissionFailure: TransferFailure = TransferFailure.ORIGINAL_ACCESS,
        crossinline block: suspend () -> Either<TransferFailure, T>): Either<TransferFailure, T> = withContext(io) {
        try { block() }
        catch (_: SecurityException) { externalFailure(permissionFailure, DiagnosticExternalFailureCode.PERMISSION_DENIED) }
        catch (_: UnsupportedOperationException) { externalFailure(TransferFailure.ORIGINAL_ACCESS, DiagnosticExternalFailureCode.PLATFORM_UNAVAILABLE) }
        catch (_: IOException) { externalFailure(TransferFailure.IO, DiagnosticExternalFailureCode.STORAGE_UNAVAILABLE) }
        catch (_: IllegalArgumentException) { externalFailure(TransferFailure.DESTINATION, DiagnosticExternalFailureCode.MALFORMED_EXTERNAL_DATA) }
        catch (_: SQLiteException) { externalFailure(TransferFailure.UNAVAILABLE, DiagnosticExternalFailureCode.PROVIDER_UNAVAILABLE) }
    }
}

private fun ExactFailure.transfer() = if (this == ExactFailure.CHANGED) TransferFailure.CHANGED else TransferFailure.UNAVAILABLE
