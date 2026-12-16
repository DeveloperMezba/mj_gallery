package com.mudlej.mjgallery.integration

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.net.Uri

internal fun wallpaperIntent(context: Context, uri: Uri, mimeType: String, title: String): Intent {
    val crop = try {
        WallpaperManager.getInstance(context).getCropAndSetWallpaperIntent(uri)
    } catch (_: IllegalArgumentException) {
        null
    }
    if (crop != null) return crop.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val attach = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(uri, mimeType).putExtra("mimeType", mimeType)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Intent.createChooser(attach, title)
}
