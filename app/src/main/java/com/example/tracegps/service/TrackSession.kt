package com.example.tracegps.service

import android.location.Location
import com.example.tracegps.data.GpsPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

object TrackSession {

    data class SessionPoi(
        val typeId: Long?,
        val typeName: String,
        val iconKey: String,
        val latitude: Double,
        val longitude: Double,
        val altitude: Double,
        val time: Long,
        /** Commentaire personnalisé (sinon le nom du type est utilisé). */
        val label: String? = null
    )

    data class State(
        val tracking: Boolean = false,
        val paused: Boolean = false,
        val segments: List<List<GpsPoint>> = emptyList(),
        val pois: List<SessionPoi> = emptyList(),
        val distanceMeters: Double = 0.0,
        val elevationGainMeters: Double = 0.0,
        val speedKmh: Double = 0.0,
        val avgSpeedKmh: Double = 0.0,
        val maxSpeedKmh: Double = 0.0,
        val durationMs: Long = 0
    ) {
        val points: List<GpsPoint> get() = segments.flatten()
        val lastPoint: GpsPoint? get() = segments.lastOrNull()?.lastOrNull()
        val pointCount: Int get() = segments.sumOf { it.size }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    fun start() {
        _state.value = State(tracking = true)
    }

    fun pause() {
        val current = _state.value
        if (current.tracking && !current.paused) {
            _state.value = current.copy(paused = true, speedKmh = 0.0)
        }
    }

    fun resume() {
        val current = _state.value
        if (current.tracking && current.paused) {
            _state.value = current.copy(
                paused = false,
                segments = current.segments + emptyList()
            )
        }
    }

    fun addPoint(point: GpsPoint) {
        val current = _state.value
        if (!current.tracking || current.paused) return
        val segments = current.segments.map { it.toList() }.toMutableList()
        if (segments.isEmpty()) segments.add(emptyList())
        val lastIndex = segments.size - 1
        val last = segments[lastIndex].lastOrNull()

        var distance = current.distanceMeters
        var elevationGain = current.elevationGainMeters
        var speed = 0.0
        var maxSpeed = current.maxSpeedKmh
        var durationMs = current.durationMs
        var avgSpeed = current.avgSpeedKmh

        if (last != null) {
            val segmentDistance = distanceBetween(last, point)
            val dtMs = (point.time - last.time).coerceAtLeast(1)
            if (isAberrant(current, segmentDistance, dtMs, point.speedMps)) return
            distance += segmentDistance
            speed = if (dtMs > 1000) segmentDistance / (dtMs / 1000.0) * 3.6 else current.speedKmh
            maxSpeed = maxOf(maxSpeed, speed)
            val altitudeDelta = point.altitude - last.altitude
            if (altitudeDelta > MIN_ALTITUDE_DELTA) elevationGain += altitudeDelta
            durationMs += dtMs
            avgSpeed = if (durationMs > 0) distance / (durationMs / 1000.0) * 3.6 else 0.0
        }

        segments[lastIndex] = segments[lastIndex] + point
        _state.value = current.copy(
            segments = segments,
            distanceMeters = distance,
            elevationGainMeters = elevationGain,
            speedKmh = speed,
            avgSpeedKmh = avgSpeed,
            maxSpeedKmh = maxSpeed,
            durationMs = durationMs
        )
    }

    fun addPoi(poi: SessionPoi) {
        val current = _state.value
        if (!current.tracking) return
        _state.value = current.copy(pois = current.pois + poi)
    }

    fun removePoi(poi: SessionPoi) {
        val current = _state.value
        _state.value = current.copy(pois = current.pois.filterNot { it == poi })
    }

    fun updatePoiLabel(poi: SessionPoi, label: String) {
        val current = _state.value
        _state.value = current.copy(
            pois = current.pois.map { if (it == poi) it.copy(label = label) else it }
        )
    }

    fun stop() {
        _state.value = _state.value.copy(tracking = false, paused = false)
    }

    fun clear() {
        _state.value = State()
    }

    fun distanceBetween(a: GpsPoint, b: GpsPoint): Double {
        val results = FloatArray(1)
        Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, results)
        return results[0].toDouble()
    }

    private fun isAberrant(state: State, segmentDistance: Double, dtMs: Long, speedMps: Double): Boolean {
        val dtSeconds = dtMs / 1000.0
        val allowedFromAvgSpeed = state.avgSpeedKmh / 3.6 * dtSeconds * MAX_SPEED_MARGIN
        val allowedFromDeviceSpeed = speedMps * dtSeconds * MAX_SPEED_MARGIN
        return segmentDistance > maxOf(allowedFromAvgSpeed, allowedFromDeviceSpeed, MIN_ALLOWED_DISTANCE_M)
    }

    private const val MIN_ALTITUDE_DELTA = 1.0
    private const val MAX_SPEED_MARGIN = 2.0
    private const val MIN_ALLOWED_DISTANCE_M = 15.0
}
