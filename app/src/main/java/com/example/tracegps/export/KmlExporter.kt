package com.example.tracegps.export

import android.content.Context
import com.example.tracegps.data.TrackEntity
import com.example.tracegps.data.PoiEntity
import com.example.tracegps.data.TrackPointEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object KmlExporter {

    private val fileFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    fun buildKml(
        track: TrackEntity,
        points: List<TrackPointEntity>,
        pois: List<PoiEntity> = emptyList()
    ): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        appendLine("<kml xmlns=\"http://www.opengis.net/kml/2.2\">")
        appendLine("  <Document>")
        appendLine("    <name>${track.name.escapeXml()}</name>")
        appendLine("    <Placemark>")
        appendLine("      <name>${track.name.escapeXml()}</name>")
        appendLine("      <description>Distance: ${"%.2f".format(track.distanceMeters / 1000.0)} km</description>")
        appendLine("      <Style id=\"traceStyle\">")
        appendLine("        <LineStyle>")
        appendLine("          <color>ff3539e5</color>")
        appendLine("          <width>4</width>")
        appendLine("        </LineStyle>")
        appendLine("      </Style>")
        appendLine("      <styleUrl>#traceStyle</styleUrl>")
        appendLine("      <LineString>")
        appendLine("        <tessellate>1</tessellate>")
        appendLine("        <altitudeMode>absolute</altitudeMode>")
        appendLine("        <coordinates>")
        append(
            points.joinToString(separator = "\n") { p ->
                "          ${p.longitude},${p.latitude},${p.altitude}"
            }
        )
        appendLine()
        appendLine("        </coordinates>")
        appendLine("      </LineString>")
        appendLine("    </Placemark>")
        for (poi in pois) {
            appendLine("    <Placemark>")
            appendLine("      <name>${poi.label.escapeXml()}</name>")
            appendLine("      <Style id=\"poi_${poi.iconKey}\">")
            appendLine("        <IconStyle>")
            appendLine("          <scale>1.2</scale>")
            appendLine("        </IconStyle>")
            appendLine("      </Style>")
            appendLine("      <styleUrl>#poi_${poi.iconKey}</styleUrl>")
            appendLine("      <Point>")
            appendLine(
                "        <coordinates>${poi.longitude},${poi.latitude},${poi.altitude}</coordinates>"
            )
            appendLine("      </Point>")
            appendLine("    </Placemark>")
        }
        appendLine("  </Document>")
        appendLine("</kml>")
    }

    fun export(
        context: Context,
        track: TrackEntity,
        points: List<TrackPointEntity>,
        pois: List<PoiEntity> = emptyList()
    ): File {
        val fileName = "trace_${fileFormat.format(Date(track.startTime))}.kml"
        val content = buildKml(track, points, pois)
        return GpxExporter.writeToDownloads(
            context, fileName, "application/vnd.google-earth.kml+xml", content
        )
    }

    private fun String.escapeXml(): String = this
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
