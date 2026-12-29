package com.jero009.openglyph.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** v2.3.3 share glue: writes a payload into cacheDir/share and hands it to the system share
 *  sheet through the FileProvider (authority com.jero009.openglyph.files) - no storage
 *  permissions, nothing outlives the share. */
object GlyphShare {
    private const val AUTHORITY = "com.jero009.openglyph.files"
    const val JSON_MIME = "application/json"

    /** The mime types the import pickers accept (OpenDocument EXTRA_MIME_TYPES): JSON-ish,
     *  binary blobs from file managers, plain text. */
    val PICK_MIMES = arrayOf("application/json", "application/octet-stream", "text/plain")

    /** Writes [content] to cacheDir/share/[fileName] (same name overwrites) and opens the chooser. */
    fun share(ctx: Context, fileName: String, content: String, mime: String = JSON_MIME) {
        val dir = File(ctx.cacheDir, "share")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, fileName)
        file.writeText(content)
        val uri = FileProvider.getUriForFile(ctx, AUTHORITY, file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, fileName))
    }

    /** WP-A6: the Glyph Museum JSON share entry — same cacheDir/share + FileProvider path as the
     *  .glyph export, file "<export name>.json", payload from glyphToMuseumJson (v4, 137 dots). */
    fun shareMuseumJson(ctx: Context, glyph: com.jero009.openglyph.data.CustomGlyph) {
        share(ctx, com.jero009.openglyph.data.sanitizeFileName(glyph.name) + ".json",
            com.jero009.openglyph.data.glyphToMuseumJson(glyph))
    }
}
