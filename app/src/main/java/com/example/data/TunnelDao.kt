package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TunnelDao {
    @Query("SELECT * FROM tunnels ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<TunnelEntity>>

    @Query("SELECT * FROM tunnels WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<TunnelEntity?>

    @Query("SELECT * FROM tunnels WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TunnelEntity?

    @Query("SELECT * FROM tunnels WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): TunnelEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: TunnelEntity): Long

    @Update
    suspend fun update(entity: TunnelEntity)

    @Delete
    suspend fun delete(entity: TunnelEntity)

    @Query("DELETE FROM tunnels WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE tunnels SET lastConnectedAt = :timestamp WHERE id = :id")
    suspend fun updateLastConnected(id: Long, timestamp: Long)
}
