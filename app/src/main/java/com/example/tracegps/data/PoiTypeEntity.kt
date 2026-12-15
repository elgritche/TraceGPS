package com.example.tracegps.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "poi_types")
data class PoiTypeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val iconKey: String
)
