package com.mudlej.mjgallery.feature.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable

@Immutable
data class LicenseProject(
    val stableId: String,
    val name: String,
    @StringRes val nameRes: Int? = null,
    val parts: List<LicenseEntry>,
) {
    val licenseNames: List<String> = parts.map(LicenseEntry::licenseName).distinct()
    val versions: List<String> = parts.map(LicenseEntry::exactVersionOrRevision).distinct()
    val copyrightNotices: List<String> = parts.map(LicenseEntry::copyrightNotice).distinct()
    val sourceUrls: List<String> = parts.map(LicenseEntry::sourceUrl).distinct()
    val licenseTexts: List<Pair<String, String>> =
        parts.distinctBy(LicenseEntry::licenseText).map { it.licenseName to it.licenseText }

    fun contains(stableId: String): Boolean = this.stableId == stableId || parts.any { it.stableId == stableId }
}

private class ProjectRule(
    val id: String,
    val name: String,
    @StringRes val nameRes: Int? = null,
    val matches: (group: String, artifact: String) -> Boolean,
)

private fun groups(vararg names: String) = { group: String, _: String -> group in names }

private val ANNOTATION_GROUPS = setOf(
    "com.google.errorprone", "com.google.j2objc", "com.google.code.findbugs", "org.checkerframework",
    "org.jspecify", "javax.inject", "jakarta.inject",
)

private val PROJECT_RULES = listOf(
    ProjectRule("material3", "Material 3 for Compose", matches = groups("androidx.compose.material3")),
    ProjectRule("material-icons", "Material icons") { group, artifact ->
        group == "androidx.compose.material" && artifact.startsWith("material-icons")
    },
    ProjectRule("compose", "Jetpack Compose") { group, _ ->
        group == "androidx.compose" || group.startsWith("androidx.compose.")
    },
    ProjectRule("compose-multiplatform", "Compose Multiplatform") { group, _ ->
        group.startsWith("org.jetbrains.compose.") || group.startsWith("org.jetbrains.androidx.")
    },
    ProjectRule("androidx-activity", "AndroidX Activity", matches = groups("androidx.activity")),
    ProjectRule("androidx-core", "AndroidX Core", matches = groups("androidx.core")),
    ProjectRule("androidx-datastore", "AndroidX DataStore", matches = groups("androidx.datastore")),
    ProjectRule("androidx-lifecycle", "AndroidX Lifecycle", matches = groups("androidx.lifecycle")),
    ProjectRule("androidx-media3", "AndroidX Media3", matches = groups("androidx.media3")),
    ProjectRule("androidx-navigation3", "AndroidX Navigation 3",
        matches = groups("androidx.navigation3", "androidx.navigationevent")),
    ProjectRule("androidx-paging", "AndroidX Paging", matches = groups("androidx.paging")),
    ProjectRule("androidx-room", "AndroidX Room", matches = groups("androidx.room", "androidx.sqlite")),
    ProjectRule("androidx-window", "AndroidX Window", matches = groups("androidx.window")),
    ProjectRule("androidx", "", R.string.settings_license_group_androidx) { group, _ -> group.startsWith("androidx.") },
    ProjectRule("kotlin", "Kotlin", matches = groups("org.jetbrains.kotlin")),
    ProjectRule("kotlinx-coroutines", "Kotlin coroutines") { group, artifact ->
        group == "org.jetbrains.kotlinx" && artifact.startsWith("kotlinx-coroutines")
    },
    ProjectRule("kotlinx-serialization", "Kotlin serialization") { group, artifact ->
        group == "org.jetbrains.kotlinx" && artifact.startsWith("kotlinx-serialization")
    },
    ProjectRule("kotlinx-collections-immutable", "Kotlin immutable collections") { group, artifact ->
        group == "org.jetbrains.kotlinx" && artifact.startsWith("kotlinx-collections-immutable")
    },
    ProjectRule("annotations", "", R.string.settings_license_group_annotations) { group, artifact ->
        group in ANNOTATION_GROUPS || (group == "org.jetbrains" && artifact == "annotations")
    },
    ProjectRule("arrow", "Arrow", matches = groups("io.arrow-kt")),
    ProjectRule("coil", "Coil", matches = groups("io.coil-kt.coil3")),
    ProjectRule("telephoto", "Telephoto", matches = groups("me.saket.telephoto")),
    ProjectRule("dagger", "Dagger and Hilt", matches = groups("com.google.dagger")),
    ProjectRule("guava", "Guava", matches = groups("com.google.guava")),
    ProjectRule("accompanist", "Accompanist", matches = groups("com.google.accompanist")),
    ProjectRule("okio", "Okio", matches = groups("com.squareup.okio")),
    ProjectRule("poko", "Poko", matches = groups("dev.drewhamilton.poko")),
    ProjectRule("relinker", "ReLinker", matches = groups("com.getkeepsafe.relinker")),
    ProjectRule("gif-drawable", "android-gif-drawable", matches = groups("pl.droidsonroids.gif")),
    ProjectRule("libwebp", "libwebp", matches = groups("org.webmproject")),
)

private val FONT_GROUPS = setOf("google-fonts", "flutter-fonts")

internal fun licenseProjects(entries: List<LicenseEntry>): List<LicenseProject> {
    val byKey = linkedMapOf<String, Pair<ProjectRule?, MutableList<LicenseEntry>>>()
    for (entry in entries) {
        val group = entry.componentName.substringBefore(':')
        val artifact = entry.componentName.substringAfter(':')
        val rule = PROJECT_RULES.firstOrNull { it.matches(group, artifact) }
        val key = rule?.id ?: if (group in FONT_GROUPS) "font-$artifact" else group
        byKey.getOrPut(key) { rule to mutableListOf() }.second += entry
    }
    return byKey.map { (key, value) ->
        val (rule, parts) = value
        val name = rule?.name ?: parts.first().componentName.substringAfter(':')
            .takeIf { key.startsWith("font-") }?.let(::fontName) ?: key
        LicenseProject(stableId = key, name = name, nameRes = rule?.nameRes, parts = parts)
    }.sortedWith(compareBy<LicenseProject> { it.nameRes != null }.thenBy { it.name.lowercase() })
}

private fun fontName(artifact: String): String =
    artifact.split('-').joinToString(" ") { word -> word.replaceFirstChar(Char::uppercaseChar) }
