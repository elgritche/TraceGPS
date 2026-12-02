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
        val distanceMeters: Double = 0.0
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
        val distance = current.distanceMeters + (last?.let { distanceBetween(it, point) } ?: 0.0)
        _state.value = current.copy(
            points = current.points + point,
            lastPoint = point,
            distanceMeters = distance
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
}
