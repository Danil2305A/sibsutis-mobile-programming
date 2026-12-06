package com.example.bugs.duel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.bugs.data.db.dao.DuelDao
import com.example.bugs.data.db.entity.DuelResultEntity
import com.example.bugs.data.model.DifficultyPreset
import com.example.bugs.data.model.GameSettings
import com.example.bugs.viewmodel.GameViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random
import kotlin.system.measureTimeMillis

enum class DuelPhase {
    LOBBY,
    WAITING_GUEST,
    MY_TURN,
    OPPONENT_TURN,
    FINISHED,
    ABORTED
}

data class DuelUiState(
    val phase: DuelPhase = DuelPhase.LOBBY,
    val roomCode: String = "",
    val isHost: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val room: DuelRoom? = null,
    val savedMatchNumber: Int = 0,
    val countdownSeconds: Int = 0,
    val isSelfDisconnected: Boolean = false,
    val opponentReconnectSecondsLeft: Int = 0
) {
    val isMatchActive: Boolean
        get() = phase == DuelPhase.WAITING_GUEST ||
                phase == DuelPhase.MY_TURN ||
                phase == DuelPhase.OPPONENT_TURN

    val isPausedByConnection: Boolean
        get() = isSelfDisconnected || opponentReconnectSecondsLeft > 0
}

class DuelViewModel(
    private val repository: DuelRepository,
    private val duelDao: DuelDao
) : ViewModel() {

    var uiState by mutableStateOf(DuelUiState())
        private set

    private var roomObserverJob: Job? = null
    private var connectionObserverJob: Job? = null
    private var reconnectTimeoutJob: Job? = null
    private var turnSyncJob: Job? = null
    private var turnStartedKey: String? = null
    private var rematchStartingForMatch: Int = 0

    private var heartbeatSenderJob: Job? = null
    private var heartbeatWatchdogJob: Job? = null
    private var lastOpponentSeenRemote: Long = 0L
    private var lastOpponentActivityLocalAt: Long = 0L

    fun createDuel(
        playerName: String,
        currentSettings: GameSettings,
        goldRateScore: Int,
        gameViewModel: GameViewModel
    ) {
        if (uiState.isLoading) return
        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            try {
                val halfDuration = (currentSettings.roundDuration / 2).coerceAtLeast(10)
                val difficulty = DifficultyPreset.from(currentSettings)
                val config = DuelConfig(
                    speed = currentSettings.speed,
                    maxBugAmount = currentSettings.maxBugAmount,
                    bonusInterval = currentSettings.bonusInterval,
                    turnDuration = halfDuration,
                    difficultyName = difficulty.name,
                    seed = Random.nextLong(),
                    goldScore = goldRateScore
                )
                val code = repository.createRoom(playerName.ifBlank { "Игрок 1" }, config)
                uiState = DuelUiState(
                    phase = DuelPhase.WAITING_GUEST,
                    roomCode = code,
                    isHost = true
                )
                startObserving(code, isHost = true, gameViewModel = gameViewModel)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isLoading = false,
                    errorMessage = "Не удалось создать комнату: ${e.localizedMessage}"
                )
            }
        }
    }

    fun joinDuel(
        roomCode: String,
        playerName: String,
        gameViewModel: GameViewModel
    ) {
        val code = roomCode.trim()
        if (code.length < 4) {
            uiState = uiState.copy(errorMessage = "Введите 4-значный код комнаты")
            return
        }
        if (uiState.isLoading) return

        viewModelScope.launch {
            uiState = uiState.copy(isLoading = true, errorMessage = null)
            val result = repository.joinRoom(code, playerName.ifBlank { "Игрок 2" })
            result.onSuccess {
                uiState = DuelUiState(
                    phase = DuelPhase.OPPONENT_TURN,
                    roomCode = code,
                    isHost = false
                )
                startObserving(code, isHost = false, gameViewModel = gameViewModel)
            }.onFailure { err ->
                uiState = uiState.copy(
                    isLoading = false,
                    errorMessage = err.message ?: "Ошибка подключения"
                )
            }
        }
    }

    fun requestRematch() {
        val room = uiState.room ?: return
        if (uiState.phase != DuelPhase.FINISHED) return

        viewModelScope.launch {
            runCatching {
                repository.requestRematch(room.roomCode, uiState.isHost)
            }
        }
    }

    private fun startObserving(roomCode: String, isHost: Boolean, gameViewModel: GameViewModel) {
        observeOwnConnection(roomCode, isHost)
        observeRoom(roomCode, isHost, gameViewModel)
        startHeartbeatLoops(roomCode, isHost)
    }

    private fun startHeartbeatLoops(roomCode: String, isHost: Boolean) {
        heartbeatSenderJob?.cancel()
        heartbeatWatchdogJob?.cancel()
        lastOpponentSeenRemote = 0L
        lastOpponentActivityLocalAt = System.currentTimeMillis()

        heartbeatSenderJob = viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                if (uiState.isMatchActive && !uiState.isSelfDisconnected) {
                    runCatching { repository.sendHeartbeat(roomCode, isHost) }
                }
            }
        }

        heartbeatWatchdogJob = viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                val state = uiState
                val isOngoingTurn = state.phase == DuelPhase.MY_TURN || state.phase == DuelPhase.OPPONENT_TURN
                if (isOngoingTurn && !state.isSelfDisconnected) {
                    val silenceMs = System.currentTimeMillis() - lastOpponentActivityLocalAt
                    if (silenceMs > SILENCE_TIMEOUT_MS) {
                        startReconnectTimeoutIfNeeded(roomCode, isHost)
                    }
                }
            }
        }
    }

    private fun observeOwnConnection(roomCode: String, isHost: Boolean) {
        connectionObserverJob?.cancel()
        connectionObserverJob = viewModelScope.launch {
            var wasDisconnected = false
            repository.observeOwnConnection().collect { connected ->
                if (!connected) {
                    if (uiState.isMatchActive) {
                        wasDisconnected = true
                        uiState = uiState.copy(isSelfDisconnected = true)
                    }
                } else {
                    if (wasDisconnected) {
                        wasDisconnected = false
                        uiState = uiState.copy(isSelfDisconnected = false)
                        if (uiState.isMatchActive || uiState.phase == DuelPhase.FINISHED) {
                            runCatching { repository.restoreConnection(roomCode, isHost) }
                        }
                    }
                }
            }
        }
    }

    private fun observeRoom(roomCode: String, isHost: Boolean, gameViewModel: GameViewModel) {
        roomObserverJob?.cancel()
        roomObserverJob = viewModelScope.launch {
            repository.observeRoom(roomCode).collect { room ->
                if (room == null) return@collect

                if (room.status == DuelStatus.ABORTED) {
                    cancelReconnectTimeout()
                    turnSyncJob?.cancel()
                    repository.cleanupDisconnectHandler()
                    uiState = uiState.copy(
                        phase = DuelPhase.ABORTED,
                        room = room,
                        countdownSeconds = 0,
                        isSelfDisconnected = false,
                        errorMessage = "Соперник покинул матч."
                    )
                    return@collect
                }

                val opponentState = if (isHost) room.guest else room.host
                val opponentConnected = opponentState?.connected ?: true
                val remoteSeen = opponentState?.lastSeen ?: 0L
                if (remoteSeen != 0L && remoteSeen != lastOpponentSeenRemote) {
                    lastOpponentSeenRemote = remoteSeen
                    lastOpponentActivityLocalAt = System.currentTimeMillis()
                }

                val isOngoingTurn = room.status == DuelStatus.HOST_TURN || room.status == DuelStatus.GUEST_TURN
                val isSilent = (System.currentTimeMillis() - lastOpponentActivityLocalAt) > SILENCE_TIMEOUT_MS

                if (!opponentConnected && isOngoingTurn) {
                    startReconnectTimeoutIfNeeded(roomCode, isHost)
                } else if (opponentConnected && !isSilent) {
                    cancelReconnectTimeout()
                }

                val newPhase = when (room.status) {
                    DuelStatus.WAITING -> DuelPhase.WAITING_GUEST
                    DuelStatus.HOST_TURN -> if (isHost) DuelPhase.MY_TURN else DuelPhase.OPPONENT_TURN
                    DuelStatus.GUEST_TURN -> if (!isHost) DuelPhase.MY_TURN else DuelPhase.OPPONENT_TURN
                    DuelStatus.FINISHED -> DuelPhase.FINISHED
                    else -> DuelPhase.ABORTED
                }

                uiState = uiState.copy(phase = newPhase, room = room)

                val turnKey = "${room.matchNumber}_${room.status}"
                if (newPhase == DuelPhase.MY_TURN && turnStartedKey != turnKey) {
                    turnStartedKey = turnKey
                    lastOpponentActivityLocalAt = System.currentTimeMillis()
                    startLocalTurn(room, isHost, gameViewModel)
                }
                if (newPhase == DuelPhase.FINISHED) {
                    cancelReconnectTimeout()
                    if (uiState.savedMatchNumber != room.matchNumber) {
                        uiState = uiState.copy(savedMatchNumber = room.matchNumber)
                        saveResult(room, isHost)
                    }
                    val bothReady = room.host.rematchReady && (room.guest?.rematchReady == true)
                    if (bothReady && isHost && rematchStartingForMatch != room.matchNumber) {
                        rematchStartingForMatch = room.matchNumber
                        runCatching {
                            repository.startRematch(room, Random.nextLong())
                        }
                    }
                }
            }
        }
    }
    private fun startReconnectTimeoutIfNeeded(roomCode: String, isHost: Boolean) {
        if (reconnectTimeoutJob?.isActive == true) return
        reconnectTimeoutJob = viewModelScope.launch {
            for (sec in RECONNECT_GRACE_SECONDS downTo 1) {
                uiState = uiState.copy(opponentReconnectSecondsLeft = sec)
                delay(1_000L)
            }
            uiState = uiState.copy(opponentReconnectSecondsLeft = 0)
            turnSyncJob?.cancel()
            runCatching {
                repository.claimTechnicalWin(roomCode, winnerIsHost = isHost)
            }
        }
    }
    private fun cancelReconnectTimeout() {
        reconnectTimeoutJob?.cancel()
        reconnectTimeoutJob = null
        if (uiState.opponentReconnectSecondsLeft != 0) {
            uiState = uiState.copy(opponentReconnectSecondsLeft = 0)
        }
    }
    private suspend fun saveResult(room: DuelRoom, isHost: Boolean) {
        val me = if (isHost) room.host else room.guest
        val opponent = if (isHost) room.guest else room.host
        val difficulty = runCatching {
            DifficultyPreset.valueOf(room.config.difficultyName)
        }.getOrDefault(DifficultyPreset.MEDIUM)
        if (me != null && opponent != null) {
            val myRoleKey = PlayerRole.fromIsHost(isHost).key
            val technicalWinner: Boolean? = when {
                room.winnerRole == myRoleKey -> true
                room.winnerRole.isNotEmpty() -> false
                else -> null
            }
            duelDao.insertDuelResult(
                DuelResultEntity(
                    myName = me.name,
                    opponentName = opponent.name,
                    myScore = me.score,
                    myHits = me.hits,
                    myMisses = me.misses,
                    opponentScore = opponent.score,
                    opponentHits = opponent.hits,
                    opponentMisses = opponent.misses,
                    difficulty = difficulty,
                    technicalWinner = technicalWinner
                )
            )
        }
    }
    private fun startLocalTurn(room: DuelRoom, isHost: Boolean, gameViewModel: GameViewModel) {
        val cfg = room.config
        val duelSettings = GameSettings(
            speed = cfg.speed,
            maxBugAmount = cfg.maxBugAmount,
            bonusInterval = cfg.bonusInterval,
            roundDuration = cfg.turnDuration
        )
        gameViewModel.startDuelTurn(
            duelSettings = duelSettings,
            turnDurationSeconds = cfg.turnDuration,
            seed = cfg.seed,
            goldScore = cfg.goldScore
        )
        turnSyncJob?.cancel()
        turnSyncJob = viewModelScope.launch {
            for (sec in COUNTDOWN_START downTo 1) {
                uiState = uiState.copy(countdownSeconds = sec)
                delay(1_000L)
            }
            uiState = uiState.copy(countdownSeconds = 0)
            val targetIntervalInMs = 120L
            while (isActive && !gameViewModel.isGameOver) {
                if (uiState.isPausedByConnection) {
                    delay(200L)
                    continue
                }
                val elapsedMs = measureTimeMillis {
                    val snapshot = DuelFieldSnapshot(
                        timestamp = System.currentTimeMillis(),
                        fieldWidth = gameViewModel.fieldWidth,
                        fieldHeight = gameViewModel.fieldHeight,
                        bugs = gameViewModel.bugs.map { bug ->
                            DuelBugSnapshot(
                                id = bug.id,
                                x = bug.x,
                                y = bug.y,
                                angle = bug.angle,
                                typename = bug.type.name
                            )
                        },
                        bonusVisible = gameViewModel.bonusVisible,
                        bonusX = gameViewModel.bonusX,
                        bonusY = gameViewModel.bonusY,
                        tiltModeActive = gameViewModel.tiltModeActive,
                    )
                    runCatching {
                        repository.updatePlayerProgress(
                            roomCode = room.roomCode,
                            isHost = isHost,
                            score = gameViewModel.score,
                            hits = gameViewModel.hits,
                            misses = gameViewModel.misses,
                            timeLeft = gameViewModel.timeLeft,
                            fieldSnapshot = snapshot,
                        )
                    }
                }
                val remainingDelay = targetIntervalInMs - elapsedMs
                if (remainingDelay > 0) {
                    delay(remainingDelay)
                }
            }
            if (gameViewModel.isGameOver && uiState.phase == DuelPhase.MY_TURN) {
                val latestRoom = uiState.room
                val opponentFinished = if (isHost) {
                    latestRoom?.guest?.finishedTurn == true
                } else {
                    latestRoom?.host?.finishedTurn == true
                }
                repository.finishTurn(
                    roomCode = room.roomCode,
                    isHost = isHost,
                    opponentFinished = opponentFinished,
                    finalScore = gameViewModel.score,
                    finalHits = gameViewModel.hits,
                    finalMisses = gameViewModel.misses,
                )
            }
        }
    }
    fun leaveOrAbortDuel(gameViewModel: GameViewModel) {
        val currentRoom = uiState.roomCode
        val wasHost = uiState.isHost
        val isActive = uiState.isMatchActive
        cancelReconnectTimeout()
        turnSyncJob?.cancel()
        roomObserverJob?.cancel()
        connectionObserverJob?.cancel()
        heartbeatSenderJob?.cancel()
        heartbeatWatchdogJob?.cancel()
        turnStartedKey = null
        rematchStartingForMatch = 0
        gameViewModel.resetGame(keepDuelConfig = false)
        viewModelScope.launch {
            if (currentRoom.isNotEmpty() && isActive) {
                runCatching { repository.abortRoom(currentRoom, wasHost) }
            } else {
                repository.cleanupDisconnectHandler()
            }
            uiState = DuelUiState()
        }
    }
    override fun onCleared() {
        super.onCleared()
        cancelReconnectTimeout()
        turnSyncJob?.cancel()
        roomObserverJob?.cancel()
        connectionObserverJob?.cancel()
        heartbeatSenderJob?.cancel()
        heartbeatWatchdogJob?.cancel()
        repository.cleanupDisconnectHandler()
    }
    companion object {
        private const val COUNTDOWN_START = 3
        private const val RECONNECT_GRACE_SECONDS = 15
        private const val SILENCE_TIMEOUT_MS = 3_000L
    }
}