package com.example.tracegps.export

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.example.tracegps.data.TrackEntity
import com.example.tracegps.data.PoiEntity
import com.example.tracegps.data.TrackPointEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object GpxExporter {

    private val utcFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }
    private val fileFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    fun buildGpx(
        track: TrackEntity,
        points: List<TrackPointEntity>,
        pois: List<PoiEntity> = emptyList()
    ): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        appendLine("<gpx version=\"1.1\" creator=\"TraceGPS\" xmlns=\"http://www.topografix.com/GPX/1/1\">")
        appendLine("  <metadata>")
        appendLine("    <name>${track.name.escape()}</name>")
        appendLine("    <time>${utcFormat.format(Date(track.startTime))}</time>")
        appendLine("  </metadata>")
        for (poi in pois) {
            appendLine(
                "  <wpt lat=\"${poi.latitude}\" lon=\"${poi.longitude}\">"
            )
            appendLine("    <ele>${poi.altitude}</ele>")
            appendLine("    <name>${poi.label.escape()}</name>")
            appendLine("    <sym>${poi.iconKey}</sym>")
            appendLine("  </wpt>")
        }
        appendLine("  <trk>")
        appendLine("    <name>${track.name.escape()}</name>")
        appendLine("    <trkseg>")
        for (p in points) {
            appendLine("      <trkpt lat=\"${p.latitude}\" lon=\"${p.longitude}\">")
            appendLine("        <ele>${p.altitude}</ele>")
            appendLine("        <time>${utcFormat.format(Date(p.time))}</time>")
            appendLine("      </trkpt>")
        }
        appendLine("    </trkseg>")
        appendLine("  </trk>")
        appendLine("</gpx>")
    }

    fun export(
        context: Context,
        track: TrackEntity,
        points: List<TrackPointEntity>,
        pois: List<PoiEntity> = emptyList()
    ): File {
        val fileName = "trace_${fileFormat.format(Date(track.startTime))}.gpx"
        val content = buildGpx(track, points, pois)
        return writeToDownloads(context, fileName, "application/gpx+xml", content)
    }

    fun writeToDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        content: String
    ): File {
        if (Environment.isExternalStorageLegacy()) {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),
                "TraceGPS"
            ).apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(content)
            return file
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        uri?.let {
            context.contentResolver.openOutputStream(it)?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
            }
        }
        return File(fileName)
    }

    private fun String.escape(): String = this
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
