package com.example.tracegps.export

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.example.tracegps.data.TrackEntity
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

    fun export(context: Context, track: TrackEntity, points: List<TrackPointEntity>): File {
        val fileName = "trace_${fileFormat.format(Date(track.startTime))}.gpx"
        val gpx = buildGpx(track, points)

        if (isExternalStorageLegacy()) {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),
                "TraceGPS"
            ).apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(gpx)
            return file
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/gpx+xml")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        uri?.let {
            context.contentResolver.openOutputStream(it)?.use { stream ->
                stream.write(gpx.toByteArray(Charsets.UTF_8))
            }
        }
        return File(fileName)
    }

    private fun buildGpx(track: TrackEntity, points: List<TrackPointEntity>): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        appendLine("<gpx version=\"1.1\" creator=\"TraceGPS\" xmlns=\"http://www.topografix.com/GPX/1/1\">")
        appendLine("  <metadata>")
        appendLine("    <name>${track.name.escape()}</name>")
        appendLine("    <time>${utcFormat.format(Date(track.startTime))}</time>")
        appendLine("  </metadata>")
        appendLine("  <trk>")
        appendLine("    <name>${track.name.escape()}</name>")
        appendLine("    <trkseg>")
        for (p in points) {
            appendLine(
                "      <trkpt lat=\"${p.latitude}\" lon=\"${p.longitude}\">"
            )
            appendLine("        <ele>${p.altitude}</ele>")
            appendLine("        <time>${utcFormat.format(Date(p.time))}</time>")
            appendLine("      </trkpt>")
        }
        appendLine("    </trkseg>")
        appendLine("  </trk>")
        appendLine("</gpx>")
    }

    private fun String.escape(): String = this
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun isExternalStorageLegacy(): Boolean =
        Environment.isExternalStorageLegacy()
}
