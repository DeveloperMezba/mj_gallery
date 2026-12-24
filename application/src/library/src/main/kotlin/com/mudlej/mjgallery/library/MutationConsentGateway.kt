package com.mudlej.mjgallery.library

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import arrow.core.Either
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

interface MutationConsentGateway {
    suspend fun create(action: MutationAction, uris: List<String>): Either<MutationFailure, IntentSender?>
}

class AndroidMutationConsentGateway @Inject constructor(
    @ApplicationContext private val context: Context,
) : MutationConsentGateway {
    override suspend fun create(action: MutationAction, uris: List<String>): Either<MutationFailure, IntentSender?> {
        require(uris.isNotEmpty() && uris.size <= 2_000)
        return try {
            val parsed = uris.map(Uri::parse)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                if (action != MutationAction.PERMANENT_DELETE) {
                    return Either.Left(MutationFailure.UNAVAILABLE)
                }
                if (context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    return Either.Left(MutationFailure.UNAVAILABLE)
                }
                for (uri in parsed) {
                    // API 29 has no delete-consent IntentSender. Try each item and let
                    // the operation's post-delete verification report partial results.
                    try {
                        context.contentResolver.delete(uri, null, null)
                    } catch (_: SecurityException) {
                        // Verification below records items that were not removed.
                    } catch (_: IllegalArgumentException) {
                        // A changed or vanished URI is likewise handled by verification.
                    }
                }
                return Either.Right(null)
            }
            val pending = when (action) {
                MutationAction.TRASH -> MediaStore.createTrashRequest(context.contentResolver, parsed, true)
                MutationAction.RESTORE -> MediaStore.createTrashRequest(context.contentResolver, parsed, false)
                MutationAction.PERMANENT_DELETE -> MediaStore.createDeleteRequest(context.contentResolver, parsed)
            }
            Either.Right(pending.intentSender)
        } catch (_: SecurityException) {
            Either.Left(MutationFailure.UNAVAILABLE)
        } catch (_: IllegalArgumentException) {
            Either.Left(MutationFailure.SOURCE_CHANGED)
        }
    }
}
