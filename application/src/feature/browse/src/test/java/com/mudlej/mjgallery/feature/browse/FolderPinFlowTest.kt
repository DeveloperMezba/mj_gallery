package com.mudlej.mjgallery.feature.browse

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.mudlej.mjgallery.library.TimelineReaderFailure
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FolderPinFlowTest {
    @Test fun failureRetainsLastSuccessfulListAndRecoveryReplacesIt() = runBlocking {
        val values = flowOf(listOf(1).right(), TimelineReaderFailure.NOT_READY.left(), emptyList<Int>().right())
            .lastGood().toList()
        assertEquals(listOf(listOf(1), listOf(1), emptyList<Int>()), values)
    }

    @Test fun aSuccessfulReadAfterAFailedFirstReadIsAChange() = runBlocking {
        val changes = flowOf(TimelineReaderFailure.DATABASE_BUSY.left(), listOf(1).right()).identityChanges().toList()
        assertEquals(listOf(Unit), changes)
    }

    @Test fun theFirstReadAndRepeatsAreNotChanges() = runBlocking {
        val changes = flowOf<Either<TimelineReaderFailure, List<Int>>>(listOf(1).right(), listOf(1).right(), listOf(2).right())
            .identityChanges().toList()
        assertEquals(listOf(Unit), changes)
    }
}
