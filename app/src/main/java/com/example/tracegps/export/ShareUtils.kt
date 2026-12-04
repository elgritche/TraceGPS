package com.example.tracegps.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.tracegps.data.TrackEntity
import com.example.tracegps.data.PoiEntity
import com.example.tracegps.data.TrackPointEntity
import java.io.File

object ShareUtils {

    const val FORMAT_GPX = "gpx"
    const val FORMAT_KML = "kml"

    fun toShareableFile(
        context: Context,
        format: String,
        track: TrackEntity,
        points: List<TrackPointEntity>,
        pois: List<PoiEntity> = emptyList()
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val content: String
        val fileName: String
        if (format == FORMAT_GPX) {
            content = GpxExporter.buildGpx(track, points, pois)
            fileName = track.name.toFileName() + ".gpx"
        } else {
            content = KmlExporter.buildKml(track, points, pois)
            fileName = track.name.toFileName() + ".kml"
        }
        return File(dir, fileName).apply { writeText(content) }
    }

    fun share(context: Context, title: String, file: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context, "${context.packageName}.fileprovider", file
        )
        val mimeType = if (file.extension == "gpx") "application/gpx+xml"
        else "application/vnd.google-earth.kml+xml"
        val intent = Intent(Intent.ACTION_SEND)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, title))
    }

    private fun String.toFileName(): String =
        this.replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_').ifEmpty { "trace" }
}
