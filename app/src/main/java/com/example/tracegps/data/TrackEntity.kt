package com.example.tracegps.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startTime: Long,
    val endTime: Long,
    val distanceMeters: Double,
    val elevationGainMeters: Double = 0.0,
    val avgSpeedKmh: Double = 0.0,
    val maxSpeedKmh: Double = 0.0,
    val durationMs: Long = 0,
    val color: Int = DEFAULT_COLOR,
    val strokeWidth: Float = DEFAULT_STROKE_WIDTH,
    val gpxPath: String? = null
) {
    companion object {
        const val DEFAULT_COLOR = 0xFFE53935.toInt()
        const val DEFAULT_STROKE_WIDTH = 8f
    }
}
