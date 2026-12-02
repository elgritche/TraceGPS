package com.example.tracegps.service

import android.location.Location
import com.example.tracegps.data.GpsPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object TrackSession {

    data class State(
        val tracking: Boolean = false,
        val points: List<GpsPoint> = emptyList(),
        val lastPoint: GpsPoint? = null,
        val distanceMeters: Double = 0.0,
        val elevationGainMeters: Double = 0.0,
        val speedKmh: Double = 0.0,
        val avgSpeedKmh: Double = 0.0,
        val maxSpeedKmh: Double = 0.0,
        val durationMs: Long = 0
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    fun start() {
        _state.value = State(tracking = true)
    }

    fun addPoint(point: GpsPoint) {
        if (!_state.value.tracking) return
        val current = _state.value
        val last = current.points.lastOrNull()
        if (last == null) {
            _state.value = current.copy(points = listOf(point), lastPoint = point)
            return
        }
        val segment = distanceBetween(last, point)
        val distance = current.distanceMeters + segment
        val dtMs = (point.time - last.time).coerceAtLeast(1)
        val speedKmh = if (dtMs > 1000) segment / (dtMs / 1000.0) * 3.6 else current.speedKmh
        val altitudeDelta = point.altitude - last.altitude
        val elevationGain = if (altitudeDelta > MIN_ALTITUDE_DELTA) {
            current.elevationGainMeters + altitudeDelta
        } else {
            current.elevationGainMeters
        }
        val elapsedMs = (point.time - current.points.first().time).coerceAtLeast(1)
        val avgSpeedKmh = distance / (elapsedMs / 1000.0) * 3.6
        _state.value = current.copy(
            points = current.points + point,
            lastPoint = point,
            distanceMeters = distance,
            elevationGainMeters = elevationGain,
            speedKmh = speedKmh,
            avgSpeedKmh = avgSpeedKmh,
            maxSpeedKmh = maxOf(current.maxSpeedKmh, speedKmh),
            durationMs = elapsedMs
        )
    }

    fun stop() {
        _state.value = _state.value.copy(tracking = false)
    }

    fun clear() {
        _state.value = State()
    }

    fun distanceBetween(a: GpsPoint, b: GpsPoint): Double {
        val results = FloatArray(1)
        Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, results)
        return results[0].toDouble()
    }

    private const val MIN_ALTITUDE_DELTA = 1.0
}
