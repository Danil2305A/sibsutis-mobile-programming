package com.example.bugs.duel

data class DuelRoom (
    val roomCode: String = "",
    val status: String = DuelStatus.WAITING,
    val createdAt: Long = 0L,
    val config: DuelConfig = DuelConfig(),
    val host: DuelPlayerState = DuelPlayerState(),
    val guest: DuelPlayerState? = null
)

data class DuelConfig(
    val speed: Int = 5,
    val maxBugAmount: Int = 10,
    val bonusInterval: Int = 10,
    val turnDuration: Int = 30, // roundDuration / 2
    val difficultyName: String = "NORMAL",
    val seed: Long = 0L,
    val goldScore: Int = 10
)

data class DuelPlayerState(
    val name: String = "",
    val connected: Boolean = false,
    val score: Int = 0,
    val hits: Int = 0,
    val misses: Int = 0,
    val timeLeft: Int = 30,
    val finishedTurn: Boolean = false
)

object DuelStatus {
    const val WAITING = "WAITING"
    const val HOST_TURN = "HOST_TURN"
    const val GUEST_TURN = "GUEST_TURN"
    const val FINISHED = "FINISHED"
    const val ABORTED = "ABORTED"
}