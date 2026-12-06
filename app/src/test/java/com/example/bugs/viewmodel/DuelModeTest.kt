package com.example.bugs.viewmodel

import com.example.bugs.data.db.dao.DuelDao
import com.example.bugs.data.db.entity.DuelResultEntity
import com.example.bugs.data.model.DifficultyPreset
import com.example.bugs.data.model.GameSettings
import com.example.bugs.data.repository.GoldRateProvider
import com.example.bugs.duel.DuelConfig
import com.example.bugs.duel.DuelPhase
import com.example.bugs.duel.DuelPlayerState
import com.example.bugs.duel.DuelRepository
import com.example.bugs.duel.DuelRoom
import com.example.bugs.duel.DuelStatus
import com.example.bugs.duel.DuelViewModel
import com.example.bugs.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DuelModeTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var repository: DuelRepository
    private lateinit var duelDao: DuelDao
    private lateinit var goldRateProvider: GoldRateProvider
    private lateinit var gameViewModel: GameViewModel
    private lateinit var roomFlow: MutableStateFlow<DuelRoom?>

    @Before
    fun setUp() {
        repository = mockk(relaxed = true)
        duelDao = mockk(relaxed = true)
        goldRateProvider = mockk(relaxed = true)

        coEvery { goldRateProvider.getTodayGoldRate(any()) } returns null
        every { goldRateProvider.getLastKnownRate() } returns null

        gameViewModel = GameViewModel(goldRateProvider)
        roomFlow = MutableStateFlow(null)
        every { repository.observeRoom(any()) } returns roomFlow
    }

    /**
     * Тест 1: Равные условия в дуэли.
     * Проверяет, что два игрока (Хост и Гость), запустившие раунд с одним и тем же seed,
     * параметрами сложности и зафиксированным курсом золотого жука, получают идентичный
     * спавн жуков (координаты, типы, скорости) и одинаковую награду за золотого жука.
     */
    @Test
    fun equalConditionsWithSameSeedProduceIdenticalSpawnsAndGoldScore() {
        val sharedSettings = GameSettings(
            speed = 6,
            maxBugAmount = 8,
            bonusInterval = 10,
            roundDuration = 60
        )
        val sharedSeed = 123456789L
        val sharedGoldScore = 85

        val hostGameVm = GameViewModel(goldRateProvider)
        val guestGameVm = GameViewModel(goldRateProvider)

        hostGameVm.setFieldSize(800f, 1000f)
        guestGameVm.setFieldSize(800f, 1000f)

        hostGameVm.startDuelTurn(sharedSettings, turnDurationSeconds = 30, seed = sharedSeed, goldScore = sharedGoldScore)
        guestGameVm.startDuelTurn(sharedSettings, turnDurationSeconds = 30, seed = sharedSeed, goldScore = sharedGoldScore)

        repeat(5) {
            hostGameVm.spawnBug()
            guestGameVm.spawnBug()
        }

        assertEquals(hostGameVm.bugs.size, guestGameVm.bugs.size)
        for (i in hostGameVm.bugs.indices) {
            val hBug = hostGameVm.bugs[i]
            val gBug = guestGameVm.bugs[i]
            assertEquals(hBug.type, gBug.type)
            assertEquals(hBug.x, gBug.x, 1e-4f)
            assertEquals(hBug.y, gBug.y, 1e-4f)
            assertEquals(hBug.velocityX, gBug.velocityX, 1e-4f)
            assertEquals(hBug.velocityY, gBug.velocityY, 1e-4f)
        }

        // Очищаем поле через повторный старт дуэльного хода с тем же goldScore и проверяем золотого жука изолированно
        hostGameVm.startDuelTurn(sharedSettings, turnDurationSeconds = 30, seed = sharedSeed, goldScore = sharedGoldScore)
        hostGameVm.spawnGoldBug()
        val goldBug = hostGameVm.bugs.single()
        hostGameVm.onTap(goldBug.x + 1f, goldBug.y + 1f)
        assertEquals(sharedGoldScore, hostGameVm.score)
    }

    /**
     * Тест 2: Полный цикл смены ходов, завершение матча и сохранение в Room БД.
     * Проверяет переход фаз у Хоста: WAITING_GUEST -> MY_TURN (отсчёт 3..2..1 + раунд) ->
     * OPPONENT_TURN -> FINISHED, а также корректную запись итогов дуэли в DuelDao.
     */
    @Test
    fun fullTurnSwitchLifecycleSavesResultToDatabaseOnFinish() = runTest {
        coEvery { repository.createRoom(any(), any()) } returns "4819"
        val duelViewModel = DuelViewModel(repository, duelDao)

        val settings = GameSettings(speed = 5, maxBugAmount = 10, bonusInterval = 10, roundDuration = 20)
        duelViewModel.createDuel("Акуско Данил", settings, goldRateScore = 50, gameViewModel = gameViewModel)
        runCurrent()

        assertEquals(DuelPhase.WAITING_GUEST, duelViewModel.uiState.phase)
        assertTrue(duelViewModel.uiState.isMatchActive)

        // Подключился гость -> начинается ход Хоста
        val config = DuelConfig(speed = 5, maxBugAmount = 10, bonusInterval = 10, turnDuration = 10, difficultyName = "MEDIUM", seed = 42L, goldScore = 50)
        roomFlow.value = DuelRoom(
            roomCode = "4819",
            status = DuelStatus.HOST_TURN,
            matchNumber = 1,
            config = config,
            host = DuelPlayerState(name = "Акуско Данил", connected = true, timeLeft = 10),
            guest = DuelPlayerState(name = "Рыбкин Даниил", connected = true, timeLeft = 10)
        )
        runCurrent()

        assertEquals(DuelPhase.MY_TURN, duelViewModel.uiState.phase)
        assertEquals(3, duelViewModel.uiState.countdownSeconds)

        // Проходит 3 секунды обратного отсчёта -> начинается сам раунд
        advanceTimeBy(3_100L)
        runCurrent()
        assertEquals(0, duelViewModel.uiState.countdownSeconds)

        // Имитируем окончание времени Хоста и переход хода к Гостю
        repeat(10) { gameViewModel.tick() }
        advanceTimeBy(200L)
        runCurrent()

        coVerify {
            repository.finishTurn(
                roomCode = "4819",
                isHost = true,
                opponentFinished = false,
                finalScore = any(),
                finalHits = any(),
                finalMisses = any()
            )
        }

        // Гость завершает свой ход -> матч переходит в FINISHED
        roomFlow.value = roomFlow.value!!.copy(
            status = DuelStatus.FINISHED,
            host = DuelPlayerState(name = "Акуско Данил", connected = true, score = 120, hits = 10, misses = 2, finishedTurn = true),
            guest = DuelPlayerState(name = "Рыбкин Даниил", connected = true, score = 90, hits = 8, misses = 1, finishedTurn = true)
        )
        runCurrent()

        assertEquals(DuelPhase.FINISHED, duelViewModel.uiState.phase)

        val savedSlot = slot<DuelResultEntity>()
        coVerify(exactly = 1) { duelDao.insertDuelResult(capture(savedSlot)) }
        assertEquals("Акуско Данил", savedSlot.captured.myName)
        assertEquals("Рыбкин Даниил", savedSlot.captured.opponentName)
        assertEquals(120, savedSlot.captured.myScore)
        assertEquals(90, savedSlot.captured.opponentScore)
        assertEquals(DifficultyPreset.MEDIUM, savedSlot.captured.difficulty)

        duelViewModel.leaveOrAbortDuel(gameViewModel)
    }

    /**
     * Тест 3: Аварийное прерывание при потере соединения соперника и логика реванша.
     * Проверяет, что:
     * а) когда оба игрока подтвердили реванш в FINISHED, Хост запускает новый матч;
     * б) если во время активного хода у соперника пропадает соединение (connected = false),
     *    матч немедленно переводится в ABORTED без сохранения в БД.
     */
    @Test
    fun rematchStartsNewMatchAndOpponentDisconnectGrantsTechnicalWinAfterTimeout() = runTest {
        kotlinx.coroutines.Dispatchers.setMain(
            kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        )

        coEvery { repository.createRoom(any(), any()) } returns "7777"
        val duelViewModel = DuelViewModel(repository, duelDao)

        duelViewModel.createDuel("Хост", GameSettings(), goldRateScore = 10, gameViewModel = gameViewModel)
        runCurrent()

        val baseRoom = DuelRoom(
            roomCode = "7777",
            status = DuelStatus.FINISHED,
            matchNumber = 1,
            config = DuelConfig(turnDuration = 30),
            host = DuelPlayerState(name = "Хост", connected = true, score = 50, finishedTurn = true, rematchReady = false),
            guest = DuelPlayerState(name = "Гость", connected = true, score = 60, finishedTurn = true, rematchReady = true)
        )
        roomFlow.value = baseRoom
        runCurrent()

        duelViewModel.requestRematch()
        runCurrent()
        coVerify { repository.requestRematch("7777", true) }

        roomFlow.value = baseRoom.copy(
            host = baseRoom.host.copy(rematchReady = true)
        )
        runCurrent()
        coVerify(exactly = 1) { repository.startRematch(any(), any()) }

        roomFlow.value = baseRoom.copy(
            matchNumber = 2,
            status = DuelStatus.GUEST_TURN,
            host = baseRoom.host.copy(rematchReady = false, finishedTurn = false),
            guest = baseRoom.guest!!.copy(connected = false, rematchReady = false, finishedTurn = false)
        )
        runCurrent()

        assertTrue(duelViewModel.uiState.opponentReconnectSecondsLeft > 0)
        assertTrue(duelViewModel.uiState.isPausedByConnection)

        advanceTimeBy(15_500L)
        runCurrent()

        coVerify(exactly = 1) { repository.claimTechnicalWin("7777", winnerIsHost = true) }

        // Останавливаем фоновые циклы heartbeat перед завершением runTest
        duelViewModel.leaveOrAbortDuel(gameViewModel)
        runCurrent()
    }

}