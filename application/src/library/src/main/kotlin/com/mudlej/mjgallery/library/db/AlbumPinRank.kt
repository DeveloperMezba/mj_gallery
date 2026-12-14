package com.mudlej.mjgallery.library.db

internal const val CAMERA_PIN_RANK = 0
internal const val SCREENSHOTS_PIN_RANK = 1
internal const val PIN_RANK_BASE = 2
internal const val UNPINNED_RANK = 1_000_000_000

private const val CAMERA_FOLDER = "camera"
private const val SCREENSHOTS_FOLDER = "screenshots"

internal fun defaultAlbumPinRank(path: String): Int {
    val folder = path.trimEnd('/').lowercase()
    return when {
        folder == CAMERA_FOLDER || folder.endsWith("/$CAMERA_FOLDER") -> CAMERA_PIN_RANK
        folder == SCREENSHOTS_FOLDER || folder.endsWith("/$SCREENSHOTS_FOLDER") -> SCREENSHOTS_PIN_RANK
        else -> UNPINNED_RANK
    }
}

internal fun manualAlbumPinRank(sequence: Long): Int = (PIN_RANK_BASE + sequence).toInt()

internal object AlbumPinRankSql {
    private const val FOLDER = "lower(rtrim(g.relativePath, '/'))"
    const val CAMERA_ALBUM = "($FOLDER = '$CAMERA_FOLDER' OR $FOLDER LIKE '%/$CAMERA_FOLDER')"
    private const val SCREENSHOTS_ALBUM = "($FOLDER = '$SCREENSHOTS_FOLDER' OR $FOLDER LIKE '%/$SCREENSHOTS_FOLDER')"
    const val DEFAULT_RANK = "CASE WHEN $CAMERA_ALBUM THEN $CAMERA_PIN_RANK " +
        "WHEN $SCREENSHOTS_ALBUM THEN $SCREENSHOTS_PIN_RANK ELSE $UNPINNED_RANK END"
    private const val MANUAL_RANK = "(SELECT CASE WHEN pin.pinned = 1 THEN $PIN_RANK_BASE + pin.sequence " +
        "ELSE $UNPINNED_RANK END FROM album_pin AS pin " +
        "WHERE pin.volumeName = g.volumeName AND pin.relativePath = g.relativePath)"
    const val RANK = "CASE WHEN EXISTS (SELECT 1 FROM album_pin) THEN COALESCE($MANUAL_RANK, $DEFAULT_RANK) " +
        "ELSE $DEFAULT_RANK END"

    fun rankOf(row: String): String =
        RANK.replace("g.volumeName", "$row.volumeName").replace("g.relativePath", "$row.relativePath")
}
