package com.mudlej.mjgallery.library

import com.mudlej.mjgallery.domain.media.AlbumId
import com.mudlej.mjgallery.domain.media.MediaKind
import com.mudlej.mjgallery.domain.media.TimelineDateSources
import com.mudlej.mjgallery.domain.media.localCaptureEpochDay
import com.mudlej.mjgallery.domain.media.timelineInstant
import com.mudlej.mjgallery.domain.memories.MemoryMilestone
import com.mudlej.mjgallery.domain.memories.MemoryMilestoneUnit
import com.mudlej.mjgallery.domain.memories.memoryCohorts
import com.mudlej.mjgallery.domain.memories.memoryDayCandidates
import com.mudlej.mjgallery.library.MemoriesTestLibrary.Companion.CAMERA
import com.mudlej.mjgallery.library.MemoriesTestLibrary.Companion.PRIMARY
import com.mudlej.mjgallery.library.db.ReconcileStagingEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoriesYearCardTest {
    @Test fun aRealPhoneLibraryGetsEveryYearCardItsSourceAlbumsCanFill(): Unit = runBlocking {
        for (zone in ZONES) {
            val library = MemoriesTestLibrary(zone)
            try {
                val phone = Phone(zone)
                library.publish(phone.rows)
                fun sources(vararg paths: String) = phone.items.filter { it.path in paths }
                library.check(phone, sources(CAMERA), "default")

                library.sources.setIncluded(AlbumId(PRIMARY, CAMERA), true)
                library.check(phone, sources(CAMERA), "customized camera")
                library.sources.resetToDefault()

                val pins = RoomPins(library.database)
                pins.pinAlbum(AlbumId(PRIMARY, WHATSAPP))
                assertTrue(library.rowCount("album_pin") > 0)
                library.check(phone, sources(CAMERA), "pinned whatsapp")
                pins.unpinAlbum(AlbumId(PRIMARY, CAMERA))
                library.check(phone, sources(CAMERA), "camera unpinned")
                pins.pinAlbum(AlbumId(PRIMARY, CAMERA))
                library.check(phone, sources(CAMERA), "camera pinned")

                library.sources.setIncluded(AlbumId(PRIMARY, WHATSAPP), true)
                library.check(phone, sources(CAMERA, WHATSAPP), "camera and whatsapp")
                library.sources.setIncluded(AlbumId(PRIMARY, CAMERA), false)
                library.check(phone, sources(WHATSAPP), "whatsapp only")
            } finally { library.close() }
        }
    }

    private suspend fun MemoriesTestLibrary.check(phone: Phone, sources: List<Item>, setup: String) {
        val byDay = sources.groupingBy { it.day }.eachCount()
        val earliestYear = phone.items.minOf { it.day }.let(LocalDate::ofEpochDay).year
        for (today in TODAYS) {
            val expected = memoryCohorts(today, earliestYear, zone.id).mapNotNull { cohort ->
                memoryDayCandidates(cohort.targetEpochDay).firstOrNull { (byDay[it] ?: 0) > 0 }
                    ?.let { Triple(cohort.milestone, it, byDay.getValue(it)) }
            }
            val year = today.minusYears(1).toEpochDay()
            val yearExpected = (year - 3..year + 3).any { (byDay[it] ?: 0) > 0 }
            val cards = cards(today, zone)
            val what = "$setup, ${zone.id}, today $today"
            assertEquals(what, yearExpected, cards.any { it.cohort.milestone == MemoryMilestone(MemoryMilestoneUnit.YEARS, 1) })
            assertEquals(what, expected, cards.map { Triple(it.cohort.milestone, it.cohort.targetEpochDay, it.count) })
        }
    }

    private class Item(val path: String, val day: Long)

    private class Phone(zone: ZoneId) {
        val rows = ArrayList<ReconcileStagingEntity>()
        val items = ArrayList<Item>()
        private var id = 1L
        private val now = LocalDateTime.of(2026, 12, 16, 22, 0).atZone(zone).toInstant().toEpochMilli()
        private val zone = zone

        init {
            var day = FIRST
            while (!day.isAfter(LAST)) {
                val epochDay = day.toEpochDay()
                if (Math.floorMod(epochDay, 13L) >= 5L) {
                    camera(day.atTime(8, 12, 30), taken = true)
                    camera(day.atTime(13, 45, 2), taken = epochDay % 2L == 0L)
                    camera(day.atTime(23, 50, 0), taken = epochDay % 3L != 0L)
                    if (epochDay % 5L == 0L) camera(day.atTime(18, 0, 0), taken = true, kind = MediaKind.VIDEO)
                }
                if (Math.floorMod(epochDay, 4L) == 1L) whatsApp(day.atTime(0, 20, 0))
                if (Math.floorMod(epochDay, 3L) == 2L) screenshot(day.atTime(10, 5, 9))
                day = day.plusDays(1)
            }
        }

        private fun camera(local: LocalDateTime, taken: Boolean, kind: MediaKind = MediaKind.IMAGE) {
            val stamp = local.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
            val name = if (kind == MediaKind.IMAGE) "IMG_$stamp.jpg" else "VID_$stamp.mp4"
            add(CAMERA, local, name, taken, kind)
        }

        private fun whatsApp(local: LocalDateTime) =
            add(WHATSAPP, local, "IMG-${local.format(DateTimeFormatter.BASIC_ISO_DATE)}-WA${"%04d".format(id % 10_000)}.jpg", false)

        private fun screenshot(local: LocalDateTime) =
            add(SCREENSHOTS, local, "Screenshot_${local.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))}.png", true)

        private fun add(path: String, local: LocalDateTime, name: String, taken: Boolean, kind: MediaKind = MediaKind.IMAGE) {
            val absolute = local.atZone(zone).toInstant().toEpochMilli()
            val addedSeconds = absolute / 1_000L + 2L
            val instant = timelineInstant(TimelineDateSources(if (taken) absolute else 0L, addedSeconds, addedSeconds, name), now, zone)
            rows += ReconcileStagingEntity(
                runId = "phone", volumeName = PRIMARY, kind = kind, mediaStoreId = id, relativePath = path,
                displayName = name, mimeType = if (kind == MediaKind.IMAGE) "image/jpeg" else "video/mp4",
                width = 4000, height = 3000, durationMillis = 0, timelineInstant = instant, dateAdded = addedSeconds,
                generationModified = id, size = 1, candidateAccessEpoch = 0, dateTakenMillis = absolute.takeIf { taken },
            )
            assertEquals(name, local.toLocalDate().toEpochDay(), localCaptureEpochDay(instant))
            items += Item(path, local.toLocalDate().toEpochDay())
            id++
        }
    }

    private companion object {
        const val WHATSAPP = "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"
        const val SCREENSHOTS = "Pictures/Screenshots/"
        val FIRST: LocalDate = LocalDate.of(2023, 11, 20)
        val LAST: LocalDate = LocalDate.of(2026, 12, 16)
        val ZONES = listOf("UTC", "Asia/Riyadh", "America/New_York", "Asia/Kolkata").map(ZoneId::of)
        val TODAYS = (listOf(LocalDate.of(2026, 12, 16), LocalDate.of(2026, 3, 1), LocalDate.of(2026, 7, 4)) +
            generateSequence(LocalDate.of(2026, 1, 1)) { it.plusDays(4) }.takeWhile { !it.isAfter(LAST) }).distinct()
    }
}
