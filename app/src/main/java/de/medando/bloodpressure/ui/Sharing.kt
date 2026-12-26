package de.medando.bloodpressure.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import de.medando.bloodpressure.domain.repository.ExportedFile

/** Opens the share sheet for [file]. */
fun Context.openShareSheet(file: ExportedFile) {
    val uri = file.uri.toUri()
    val send = Intent(Intent.ACTION_SEND)
        .setType(file.mimeType)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Lets the share sheet preview the file.
    send.clipData = ClipData.newRawUri(null, uri)
    startActivity(Intent.createChooser(send, null))
}
