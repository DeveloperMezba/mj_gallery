package com.mudlej.mjgallery.feature.browse

import android.database.sqlite.SQLiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PinWritesTest {
    @Test fun `a failed write is reported and the next one still runs`() = runBlocking {
        val writes = PinWrites(CoroutineScope(Dispatchers.Unconfined))
        var ran = 0
        writes.launch { ran++; throw SQLiteException("full") }
        assertEquals(Unit, writes.failed.first())
        writes.launch { ran++ }
        assertEquals(2, ran)
    }

    @Test fun `a cancelled write is not reported as a failure`() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val writes = PinWrites(scope)
        writes.launch { throw CancellationException("left") }
        assertNull(withTimeoutOrNull(50) { writes.failed.first() })
        assertTrue(scope.isActive)
    }
}
