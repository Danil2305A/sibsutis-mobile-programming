package com.example.bugs.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.example.bugs.data.db.entity.DuelResultEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DuelDao {
    @Insert
    suspend fun insertDuelResult(result: DuelResultEntity)

    @Query("SELECT * FROM duel_results ORDER BY playedAt DESC")
    fun observeAllDuels(): Flow<List<DuelResultEntity>>
}