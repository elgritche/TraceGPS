package com.example.tracegps.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pois")
data class PoiEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val typeId: Long?,
    val latitude: Double,
    val longitude: Double,
    val altitude: Double,
    val time: Long,
    val label: String,
    val iconKey: String
)
