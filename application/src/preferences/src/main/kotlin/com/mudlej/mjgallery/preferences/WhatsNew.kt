package com.mudlej.mjgallery.preferences

enum class WhatsNewStep { SHOW, MARK_SEEN, NONE }

fun whatsNewStep(shown: String?, release: String, updated: () -> Boolean): WhatsNewStep = when {
    shown != null -> if (releaseParts(release) > releaseParts(shown)) WhatsNewStep.SHOW else WhatsNewStep.NONE
    updated() -> WhatsNewStep.SHOW
    else -> WhatsNewStep.MARK_SEEN
}

fun installedAsUpdate(firstInstallTime: Long, lastUpdateTime: Long): Boolean = lastUpdateTime > firstInstallTime

private fun releaseParts(release: String): ReleaseParts = ReleaseParts(release.split('.').map { it.toIntOrNull() ?: 0 })

private class ReleaseParts(private val parts: List<Int>) : Comparable<ReleaseParts> {
    override fun compareTo(other: ReleaseParts): Int {
        for (index in 0 until maxOf(parts.size, other.parts.size)) {
            val difference = parts.getOrElse(index) { 0 }.compareTo(other.parts.getOrElse(index) { 0 })
            if (difference != 0) return difference
        }
        return 0
    }
}
