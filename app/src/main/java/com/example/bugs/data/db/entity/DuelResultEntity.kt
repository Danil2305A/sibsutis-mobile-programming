package com.example.bugs.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.bugs.data.model.DifficultyPreset

@Entity(tableName = "duel_results")
data class DuelResultEntity (
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val myName: String,
    val opponentName: String,
    val myScore: Int,
    val myHits: Int,
    val myMisses: Int,
    val opponentScore: Int,
    val opponentHits: Int,
    val opponentMisses: Int,
    val difficulty: DifficultyPreset,
    val technicalWinner: Boolean? = null,
    val playedAt: Long = System.currentTimeMillis()
)