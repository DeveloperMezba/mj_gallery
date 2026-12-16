package com.mudlej.mjgallery.feature.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LicenseProjectsTest {
    private val projects = licenseProjects(
        listOf(
            part("androidx.activity:activity-compose:1.13.0"),
            part("androidx.compose.material3:material3:1.5.0"),
            part("androidx.compose.ui:ui-android:1.13.0"),
            part("androidx.compose.ui:ui:1.13.0"),
            part("androidx.exifinterface:exifinterface:1.4.0"),
            part("androidx.lifecycle:lifecycle-runtime-android:2.10.0"),
            part("androidx.lifecycle:lifecycle-runtime:2.10.0"),
            part("com.example.new:thing:1.0", license = "MIT"),
            part("com.google.errorprone:error_prone_annotations:2.0", license = "Apache-2.0"),
            part("flutter-fonts:noto-naskh-arabic:abc", license = "OFL-1.1"),
            part("flutter-fonts:roboto-slab:abc"),
            part("org.checkerframework:checker-qual:3.0", license = "MIT"),
        ),
    )

    @Test
    fun `parts of one project collapse into one named row`() {
        val byId = projects.associateBy { it.stableId }
        assertEquals(2, byId.getValue("androidx-lifecycle").parts.size)
        assertEquals("AndroidX Lifecycle", byId.getValue("androidx-lifecycle").name)
        assertEquals(2, byId.getValue("compose").parts.size)
        assertEquals("Material 3 for Compose", byId.getValue("material3").name)
        assertEquals(listOf("2.10.0"), byId.getValue("androidx-lifecycle").versions)
    }

    @Test
    fun `fonts stay separate and unknown groups still show`() {
        val names = projects.map { it.name }
        assertTrue("Noto Naskh Arabic" in names)
        assertTrue("Roboto Slab" in names)
        assertTrue("com.example.new" in names)
    }

    @Test
    fun `generic groups sort last and keep each part's license`() {
        assertEquals(listOf("androidx", "annotations"), projects.takeLast(2).map { it.stableId })
        assertEquals(listOf("Apache-2.0", "MIT"), projects.last().licenseNames)
        assertEquals(projects.dropLast(2).map { it.name.lowercase() }, projects.dropLast(2).map { it.name.lowercase() }.sorted())
    }

    @Test
    fun `old part ids still find their project`() {
        val project = projects.single { it.contains("androidx.lifecycle:lifecycle-runtime:2.10.0") }
        assertEquals("androidx-lifecycle", project.stableId)
    }

    private fun part(coordinate: String, license: String = "Apache-2.0") = LicenseEntry(
        stableId = coordinate,
        componentName = coordinate.substringBeforeLast(':'),
        exactVersionOrRevision = coordinate.substringAfterLast(':'),
        copyrightNotice = "Copyright",
        licenseName = license,
        sourceUrl = "https://example.invalid",
        licenseText = "$license text",
    )
}
