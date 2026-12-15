package com.example.tracegps.data

data class GpsPoint(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double,
    val time: Long,
    val speedMps: Double = 0.0
)
