package com.example.tracegps.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrack(track: TrackEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoints(points: List<TrackPointEntity>)

    @Query("SELECT * FROM tracks ORDER BY startTime DESC")
    fun observeTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id = :trackId")
    suspend fun getTrack(trackId: Long): TrackEntity?

    @Query("SELECT * FROM track_points WHERE trackId = :trackId ORDER BY time ASC")
    suspend fun getPoints(trackId: Long): List<TrackPointEntity>

    @Query("DELETE FROM track_points WHERE trackId = :trackId")
    suspend fun deletePoints(trackId: Long)

    @Update
    suspend fun updateTrack(track: TrackEntity)

    @Query("DELETE FROM tracks WHERE id = :trackId")
    suspend fun deleteTrack(trackId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPoi(poi: PoiEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPois(pois: List<PoiEntity>)

    @Query("SELECT * FROM pois WHERE trackId = :trackId ORDER BY time ASC")
    suspend fun getPois(trackId: Long): List<PoiEntity>

    @Query("DELETE FROM pois WHERE trackId = :trackId")
    suspend fun deletePois(trackId: Long)

    @Insert
    suspend fun insertPoiType(type: PoiTypeEntity): Long

    @Update
    suspend fun updatePoiType(type: PoiTypeEntity)

    @Query("DELETE FROM poi_types WHERE id = :typeId")
    suspend fun deletePoiType(typeId: Long)

    @Query("SELECT * FROM poi_types ORDER BY name ASC")
    fun observePoiTypes(): Flow<List<PoiTypeEntity>>

    @Query("SELECT * FROM poi_types ORDER BY name ASC")
    suspend fun getPoiTypes(): List<PoiTypeEntity>

    @Query("SELECT COUNT(*) FROM poi_types")
    suspend fun countPoiTypes(): Int

    @Query("SELECT COUNT(*) FROM pois WHERE typeId = :typeId")
    suspend fun countPoisOfType(typeId: Long): Int
}
