package com.example.tracegps.navigation

import android.content.Context
import android.speech.tts.TextToSpeech
import android.location.Location
import com.example.tracegps.R
import com.example.tracegps.data.GpsPoint
import java.util.Locale

class Navigator(private val context: Context) {

    data class NavInfo(
        val progressMeters: Double,
        val remainingMeters: Double,
        val deviationMeters: Double
    )

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var voiceEnabled = false

    private var points: List<GpsPoint> = emptyList()
    private var cumulative: DoubleArray = DoubleArray(0)
    private var totalMeters = 0.0

    private var lastDeviationAnnounceMs = 0L
    private var lastMilestone = 0

    fun start(trackPoints: List<GpsPoint>, voice: Boolean) {
        points = trackPoints
        voiceEnabled = voice
        cumulative = DoubleArray(trackPoints.size)
        for (i in 1 until trackPoints.size) {
            cumulative[i] = cumulative[i - 1] + distance(trackPoints[i - 1], trackPoints[i])
        }
        totalMeters = cumulative.lastOrNull() ?: 0.0
        lastMilestone = 0

        if (voiceEnabled) {
            tts = TextToSpeech(context) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    tts?.language = Locale.FRENCH
                }
            }
            speak(context.getString(R.string.nav_intro, totalMeters / 1000.0))
        }
    }

    fun onGpsUpdate(point: GpsPoint): NavInfo? {
        if (points.isEmpty()) return null
        var bestIndex = 0
        var bestDistance = Double.MAX_VALUE
        for (i in points.indices) {
            val d = distance(point, points[i])
            if (d < bestDistance) {
                bestDistance = d
                bestIndex = i
            }
        }
        val progress = cumulative[bestIndex]
        val remaining = (totalMeters - progress).coerceAtLeast(0.0)
        announceIfNeeded(point, bestIndex, progress, remaining, bestDistance)
        return NavInfo(progress, remaining, bestDistance)
    }

    private fun announceIfNeeded(
        point: GpsPoint,
        bestIndex: Int,
        progress: Double,
        remaining: Double,
        deviation: Double
    ) {
        if (!voiceEnabled || !ttsReady) return
        val now = System.currentTimeMillis()

        val km = (progress / 1000.0).toInt()
        if (km > lastMilestone && now - lastDeviationAnnounceMs > 10_000) {
            lastMilestone = km
            lastDeviationAnnounceMs = now
            if (bestIndex >= points.size - 1) {
                speak(context.getString(R.string.nav_arrival))
            } else {
                speak(context.getString(R.string.nav_km, km, remaining / 1000.0))
            }
            return
        }

        if (deviation > DEVIATION_THRESHOLD_M && now - lastDeviationAnnounceMs > 60_000) {
            lastDeviationAnnounceMs = now
            speak(context.getString(R.string.nav_deviation, deviation.toInt()))
        }
    }

    private fun speak(text: String) {
        if (!voiceEnabled) return
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, text.hashCode().toString())
    }

    /**
     * Annonce vocale immédiate, indépendante du réglage de la navigation
     * (utilisé par exemple pour les alertes radar).
     */
    fun speakNow(text: String) {
        if (!ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "radar_${System.currentTimeMillis()}")
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }

    private fun distance(a: GpsPoint, b: GpsPoint): Double {
        val results = FloatArray(1)
        Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, results)
        return results[0].toDouble()
    }

    companion object {
        const val DEVIATION_THRESHOLD_M = 75.0
    }
}
