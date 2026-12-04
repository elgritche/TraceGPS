package com.example.tracegps.importer

import android.util.Xml
import com.example.tracegps.data.GpsPoint
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

object KmlImporter {

    fun parse(input: InputStream, fallbackName: String): ImportedTrack {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)

        var docName = ""
        var placemarkName = ""
        var inPlacemark = false
        var inPoint = false
        var coordinates: String? = null
        val points = mutableListOf<GpsPoint>()
        val pois = mutableListOf<ImportedPoi>()
        var baseTime = System.currentTimeMillis()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "Placemark" -> {
                        inPlacemark = true
                        placemarkName = ""
                        inPoint = false
                        coordinates = null
                    }
                    "Point" -> inPoint = true
                    "name" -> {
                        val value = parser.nextText().trim()
                        if (inPlacemark && placemarkName.isEmpty()) {
                            placemarkName = value
                        } else if (!inPlacemark && docName.isEmpty()) {
                            docName = value
                        }
                    }
                    "coordinates" -> coordinates = parser.nextText().trim()
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "Placemark" -> {
                        inPlacemark = false
                        val coords = coordinates
                        if (!coords.isNullOrEmpty()) {
                            if (inPoint) {
                                val tuple = parseTuple(coords)
                                tuple?.let { (lon, lat, alt) ->
                                    pois.add(
                                        ImportedPoi(lat, lon, alt, baseTime, placemarkName.ifEmpty { "POI" })
                                    )
                                }
                            } else {
                                for (tupleText in coords.split(Regex("\\s+"))) {
                                    parseTuple(tupleText)?.let { (lon, lat, alt) ->
                                        points.add(GpsPoint(lat, lon, alt, baseTime))
                                        baseTime += 1000
                                    }
                                }
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }

        val ordered = points.sortedBy { it.time }
        return ImportedTrack(
            name = docName.ifEmpty { placemarkName.ifEmpty { fallbackName } },
            points = ordered,
            pois = pois
        )
    }

    private fun parseTuple(text: String): Triple<Double, Double, Double>? {
        val parts = text.split(",")
        if (parts.size < 2) return null
        val lon = parts[0].trim().toDoubleOrNull() ?: return null
        val lat = parts[1].trim().toDoubleOrNull() ?: return null
        val alt = parts.getOrNull(2)?.trim()?.toDoubleOrNull() ?: 0.0
        return Triple(lon, lat, alt)
    }
}
