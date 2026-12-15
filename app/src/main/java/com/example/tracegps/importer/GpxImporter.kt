package com.example.tracegps.importer

import android.util.Xml
import com.example.tracegps.data.GpsPoint
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

data class ImportedPoi(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double,
    val time: Long,
    val label: String
)

data class ImportedTrack(
    val name: String,
    val points: List<GpsPoint>,
    val pois: List<ImportedPoi>
)

object GpxImporter {

    fun parse(input: InputStream, fallbackName: String): ImportedTrack {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)

        var name = ""
        val points = mutableListOf<GpsPoint>()
        val pois = mutableListOf<ImportedPoi>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "trkpt", "wpt", "rtept" -> {
                        val isWaypoint = parser.name == "wpt"
                        val lat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull()
                        val lon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull()
                        val extra = readInner(parser)
                        if (lat != null && lon != null) {
                            val time = extra.second ?: System.currentTimeMillis()
                            val point = GpsPoint(lat, lon, extra.first ?: 0.0, time)
                            if (isWaypoint) {
                                pois.add(
                                    ImportedPoi(
                                        latitude = lat,
                                        longitude = lon,
                                        altitude = extra.first ?: 0.0,
                                        time = time,
                                        label = extra.third ?: "POI"
                                    )
                                )
                            } else {
                                points.add(point)
                            }
                        }
                    }
                    "name" -> {
                        if (name.isEmpty()) {
                            name = parser.nextText().trim()
                        }
                    }
                }
            }
            event = parser.next()
        }

        val ordered = points.sortedBy { it.time }
        return ImportedTrack(
            name = name.ifEmpty { fallbackName },
            points = ordered,
            pois = pois
        )
    }

    private fun readInner(parser: XmlPullParser): Triple<Double?, Long?, String?> {
        var ele: Double? = null
        var time: Long? = null
        var label: String? = null
        val start = parser.name
        var event = parser.eventType
        while (!(event == XmlPullParser.END_TAG && parser.name == start)) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "ele" -> ele = parser.nextText().toDoubleOrNull()
                    "time" -> time = parseTime(parser.nextText())
                    "name" -> label = parser.nextText().trim()
                    else -> skip(parser)
                }
            }
            event = parser.next()
        }
        return Triple(ele, time, label)
    }

    private fun parseTime(value: String): Long? = runCatching {
        java.time.Instant.parse(value).toEpochMilli()
    }.getOrElse {
        runCatching {
            java.time.LocalDateTime.parse(value.take(19))
                .atZone(java.time.ZoneId.systemDefault())
                .toInstant().toEpochMilli()
        }.getOrNull()
    }

    private fun skip(parser: XmlPullParser) {
        if (parser.eventType != XmlPullParser.START_TAG) return
        var depth = 1
        while (depth != 0) {
            when (parser.next()) {
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.START_TAG -> depth++
            }
        }
    }
}
