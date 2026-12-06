package com.example.bugs.duel

data class DuelRoom(
    val roomCode: String = "",
    val status: String = DuelStatus.WAITING,
    val createdAt: Long = 0L,
    val matchNumber: Int = 1,
    val winnerRole: String = "",
    val config: DuelConfig = DuelConfig(),
    val host: DuelPlayerState = DuelPlayerState(),
    val guest: DuelPlayerState? = null,
    val liveField: DuelFieldSnapshot = DuelFieldSnapshot(),
)

data class DuelConfig(
    val speed: Int = 5,
    val maxBugAmount: Int = 10,
    val bonusInterval: Int = 10,
    val turnDuration: Int = 30,
    val difficultyName: String = "NORMAL",
    val seed: Long = 0L,
    val goldScore: Int = 10,
)

data class DuelPlayerState(
    val name: String = "",
    val connected: Boolean = false,
    val lastSeen: Long = 0L,
    val score: Int = 0,
    val hits: Int = 0,
    val misses: Int = 0,
    val timeLeft: Int = 30,
    val finishedTurn: Boolean = false,
    val rematchReady: Boolean = false,
)

object DuelStatus {
    const val WAITING = "WAITING"
    const val HOST_TURN = "HOST_TURN"
    const val GUEST_TURN = "GUEST_TURN"
    const val FINISHED = "FINISHED"
    const val ABORTED = "ABORTED"
}

data class DuelBugSnapshot(
    val id: Long = 0L,
    val x: Float = 0f,
    val y: Float = 0f,
    val angle: Float = 0f,
    val typename: String = "NORMAL",
)

data class DuelFieldSnapshot(
    val timestamp: Long = 0L,
    val fieldWidth: Float = 1000f,
    val fieldHeight: Float = 1000f,
    val bugs: List<DuelBugSnapshot> = emptyList(),
    val bonusVisible: Boolean = false,
    val bonusX: Float = 0f,
    val bonusY: Float = 0f,
    val tiltModeActive: Boolean = false,
)