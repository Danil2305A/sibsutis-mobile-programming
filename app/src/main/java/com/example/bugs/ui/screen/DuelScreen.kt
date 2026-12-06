package com.example.bugs.ui.screen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.bugs.data.db.entity.PlayerEntity
import com.example.bugs.data.model.BugType
import com.example.bugs.data.model.DifficultyPreset
import com.example.bugs.data.model.GameSettings
import com.example.bugs.data.repository.GoldRateProvider
import com.example.bugs.duel.DuelFieldSnapshot
import com.example.bugs.duel.DuelPhase
import com.example.bugs.duel.DuelUiState
import com.example.bugs.duel.DuelViewModel
import com.example.bugs.viewmodel.GameViewModel
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.seconds
import com.example.bugs.R
import com.example.bugs.duel.DuelBugSnapshot
import com.example.bugs.ui.components.GameLoopEffect

@Composable
fun DuelScreen(
    duelViewModel: DuelViewModel,
    currentPlayer: PlayerEntity?,
    currentSettings: GameSettings
) {
    val gameViewModel: GameViewModel = koinViewModel()
    val goldRateProvider: GoldRateProvider = koinInject()
    val state = duelViewModel.uiState

    val difficultyTitle = DifficultyPreset.from(currentSettings).title
    val goldRateScore = remember {
        ((goldRateProvider.getLastKnownRate() ?: 1000.0) / 100.0)
            .toInt()
            .coerceAtLeast(10)
    }

    when (state.phase) {
        DuelPhase.LOBBY -> DuelLobbySection(
            state = state,
            currentPlayer = currentPlayer,
            difficultyTitle = difficultyTitle,
            halfRoundSeconds = currentSettings.roundDuration / 2,
            onCreate = {
                duelViewModel.createDuel(
                    playerName = currentPlayer?.fullName ?: "Игрок 1",
                    currentSettings = currentSettings,
                    goldRateScore = goldRateScore,
                    gameViewModel = gameViewModel
                )
            },
            onJoin = { code ->
                duelViewModel.joinDuel(
                    roomCode = code,
                    playerName = currentPlayer?.fullName ?: "Игрок 2",
                    gameViewModel = gameViewModel
                )
            }
        )
        DuelPhase.WAITING_GUEST -> DuelWaitingSection(
            roomCode = state.roomCode,
            onCancel = { duelViewModel.leaveOrAbortDuel(gameViewModel) }
        )
        DuelPhase.MY_TURN -> DuelMyTurnSection(
            state = state,
            gameViewModel = gameViewModel,
            onSurrender = { duelViewModel.leaveOrAbortDuel(gameViewModel) }
        )
        DuelPhase.OPPONENT_TURN -> DuelOpponentTurnSection(
            state = state,
            onAbort = { duelViewModel.leaveOrAbortDuel(gameViewModel) }
        )
        DuelPhase.FINISHED -> DuelFinishedSection(
            state = state,
            onRematch = { duelViewModel.requestRematch() },
            onBackToLobby = { duelViewModel.leaveOrAbortDuel(gameViewModel) }
        )
        DuelPhase.ABORTED -> DuelAbortedSection(
            errorMessage = state.errorMessage,
            onBackToLobby = { duelViewModel.leaveOrAbortDuel(gameViewModel) }
        )
    }
}

private object DuelLobbyDimens {
    val ScreenPadding = 20.dp
    val SectionSpacing = 16.dp
    val CardPadding = 16.dp
    val CardItemSpacing = 8.dp
}

private object RoomCodeConstraints {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 6
}

@Composable
private fun DuelLobbySection(
    state: DuelUiState,
    currentPlayer: PlayerEntity?,
    difficultyTitle: String,
    halfRoundSeconds: Int,
    onCreate: () -> Unit,
    onJoin: (String) -> Unit
) {
    var joinCodeInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(DuelLobbyDimens.ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(
            space = DuelLobbyDimens.SectionSpacing,
            alignment = Alignment.CenterVertically
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Игрок: ${currentPlayer?.fullName ?: "Не выбран (будет «Игрок»)"}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(DuelLobbyDimens.CardPadding),
                verticalArrangement = Arrangement.spacedBy(DuelLobbyDimens.CardItemSpacing)
            ) {
                Text("Создать комнату", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Сложность: $difficultyTitle, ход по $halfRoundSeconds сек.",
                    style = MaterialTheme.typography.bodySmall
                )
                Button(
                    onClick = onCreate,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Создать комнату")
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(DuelLobbyDimens.CardPadding),
                verticalArrangement = Arrangement.spacedBy(DuelLobbyDimens.CardItemSpacing)
            ) {
                Text("Войти по коду", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = joinCodeInput,
                    onValueChange = { input ->
                        val digitsOnly = input.filter(Char::isDigit)
                        if (digitsOnly.length <= RoomCodeConstraints.MAX_LENGTH) {
                            joinCodeInput = digitsOnly
                        }
                    },
                    label = { Text("Код комнаты") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onJoin(joinCodeInput) },
                    enabled = !state.isLoading && joinCodeInput.length >= RoomCodeConstraints.MIN_LENGTH,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Подключиться")
                }
            }
        }

        state.errorMessage?.let { error ->
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}


@Composable
private fun DuelWaitingSection(
    roomCode: String,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Ожидание соперника...", style = MaterialTheme.typography.titleLarge)
        Text(
            text = roomCode,
            style = MaterialTheme.typography.displayLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text("Сообщите этот код второму игроку")
        CircularProgressIndicator()
        OutlinedButton(onClick = onCancel) {
            Text("Отменить")
        }
    }
}

@Composable
private fun DuelMyTurnSection(
    state: DuelUiState,
    gameViewModel: GameViewModel,
    onSurrender: () -> Unit
) {
    val isGameRunning = state.countdownSeconds == 0 && !state.isPausedByConnection
    GameLoopEffect(gameViewModel, isRunning = isGameRunning)

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ВАШ ХОД (Комната #${state.roomCode})", fontWeight = FontWeight.Bold)
                TextButton(onClick = onSurrender) {
                    Text("Сдаться")
                }
            }
        }
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center
        ) {
            GameField(viewModel = gameViewModel, showGameOverDialog = false)

            ConnectionPauseOverlay(state = state)
        }
    }
}



private object OpponentTurnConfig {
    const val INTERPOLATION_DURATION_MS = 140
    const val FULL_CIRCLE_DEGREES = 360f
    const val HALF_CIRCLE_DEGREES = 180f
    const val ANGLE_WRAP_OFFSET = 540f
    const val BONUS_SIZE = 120f
    const val BONUS_ROTATION_DEGREES = -25f
    const val MIN_FIELD_DIMENSION = 1f

    val HeaderHorizontalPadding = 16.dp
    val HeaderVerticalPadding = 8.dp
    val FieldBorderWidth = 1.dp
}

private fun DuelBugSnapshot.interpolateTo(target: DuelBugSnapshot, t: Float): DuelBugSnapshot {
    val deltaAngle = ((target.angle - angle + OpponentTurnConfig.ANGLE_WRAP_OFFSET) %
            OpponentTurnConfig.FULL_CIRCLE_DEGREES) - OpponentTurnConfig.HALF_CIRCLE_DEGREES
    return target.copy(
        x = x + (target.x - x) * t,
        y = y + (target.y - y) * t,
        angle = angle + deltaAngle * t
    )
}

@Composable
private fun DuelOpponentTurnSection(
    state: DuelUiState,
    onAbort: () -> Unit
) {
    val room = state.room
    val opponent = if (state.isHost) room?.guest else room?.host
    val liveField = room?.liveField ?: DuelFieldSnapshot()

    val interpolatedBugs = rememberInterpolatedBugs(liveField)

    Column(modifier = Modifier.fillMaxSize()) {
        OpponentTurnHeader(
            opponentName = opponent?.name ?: "Соперник",
            score = opponent?.score ?: 0,
            timeLeft = opponent?.timeLeft ?: 0,
            onAbort = onAbort
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            OpponentLiveField(
                liveField = liveField,
                bugs = interpolatedBugs,
                modifier = Modifier.fillMaxSize()
            )
            ConnectionPauseOverlay(state = state)
        }
    }
}


@Composable
private fun rememberInterpolatedBugs(liveField: DuelFieldSnapshot): List<DuelBugSnapshot> {
    var prevBugs by remember { mutableStateOf<Map<Long, DuelBugSnapshot>>(emptyMap()) }
    var currBugs by remember { mutableStateOf<Map<Long, DuelBugSnapshot>>(emptyMap()) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(liveField.timestamp) {
        if (liveField.timestamp == 0L) return@LaunchedEffect
        val currentT = progress.value
        prevBugs = currBugs.mapValues { (id, target) ->
            (prevBugs[id] ?: target).interpolateTo(target, currentT)
        }
        currBugs = liveField.bugs.associateBy { it.id }
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = OpponentTurnConfig.INTERPOLATION_DURATION_MS,
                easing = LinearEasing
            )
        )
    }

    val t = progress.value
    return currBugs.values.map { target ->
        (prevBugs[target.id] ?: target).interpolateTo(target, t)
    }
}

@Composable
private fun OpponentTurnHeader(
    opponentName: String,
    score: Int,
    timeLeft: Int,
    onAbort: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = OpponentTurnConfig.HeaderHorizontalPadding,
                    vertical = OpponentTurnConfig.HeaderVerticalPadding
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(text = "Ходит: $opponentName", fontWeight = FontWeight.Bold)
                Text(
                    text = "Счёт: $score | Время: ${timeLeft}с",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            TextButton(onClick = onAbort) {
                Text("Прервать")
            }
        }
    }
}

@Composable
private fun OpponentLiveField(
    liveField: DuelFieldSnapshot,
    bugs: List<DuelBugSnapshot>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bugImages = remember {
        BugType.entries.associateWith {
            ImageBitmap.imageResource(context.resources, it.imageRes)
        }
    }
    val bonusImage = remember {
        ImageBitmap.imageResource(context.resources, R.drawable.bonus_tilt)
    }

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        val safeWidth = liveField.fieldWidth.coerceAtLeast(OpponentTurnConfig.MIN_FIELD_DIMENSION)
        val safeHeight = liveField.fieldHeight.coerceAtLeast(OpponentTurnConfig.MIN_FIELD_DIMENSION)
        val scale = minOf(constraints.maxWidth / safeWidth, constraints.maxHeight / safeHeight)

        val density = LocalDensity.current
        val canvasWidthDp = with(density) { (liveField.fieldWidth * scale).toDp() }
        val canvasHeightDp = with(density) { (liveField.fieldHeight * scale).toDp() }

        Canvas(
            modifier = Modifier
                .size(width = canvasWidthDp, height = canvasHeightDp)
                .border(OpponentTurnConfig.FieldBorderWidth, MaterialTheme.colorScheme.outlineVariant)
        ) {
            bugs.forEach { bug ->
                val type = runCatching { BugType.valueOf(bug.typename) }.getOrDefault(BugType.NORMAL)
                drawRotatedSprite(
                    image = bugImages.getValue(type),
                    x = bug.x,
                    y = bug.y,
                    size = type.size,
                    angle = bug.angle,
                    scale = scale
                )
            }

            if (liveField.bonusVisible) {
                drawRotatedSprite(
                    image = bonusImage,
                    x = liveField.bonusX,
                    y = liveField.bonusY,
                    size = OpponentTurnConfig.BONUS_SIZE,
                    angle = OpponentTurnConfig.BONUS_ROTATION_DEGREES,
                    scale = scale
                )
            }
        }
    }
}

private fun DrawScope.drawRotatedSprite(
    image: ImageBitmap,
    x: Float,
    y: Float,
    size: Float,
    angle: Float,
    scale: Float
) {
    val half = size / 2f
    val centerX = (x + half) * scale
    val centerY = (y + half) * scale
    val sizePx = size * scale
    val halfPx = sizePx / 2f

    withTransform({
        translate(left = centerX, top = centerY)
        rotate(degrees = angle, pivot = Offset.Zero)
    }) {
        drawImage(
            image = image,
            dstOffset = IntOffset((-halfPx).toInt(), (-halfPx).toInt()),
            dstSize = IntSize(sizePx.toInt(), sizePx.toInt())
        )
    }
}



@Composable
private fun DuelFinishedSection(
    state: DuelUiState,
    onRematch: () -> Unit,
    onBackToLobby: () -> Unit
) {
    val room = state.room
    val me = if (state.isHost) room?.host else room?.guest
    val opponent = if (state.isHost) room?.guest else room?.host

    val myScore = me?.score ?: 0
    val oppScore = opponent?.score ?: 0

    val myRoleKey = if (state.isHost) "host" else "guest"
    val winnerRole = room?.winnerRole.orEmpty()

    val (title, subtitle) = when {
        winnerRole == myRoleKey -> "Техническая победа!" to "Соперник не вернулся в игру"
        winnerRole.isNotEmpty() -> "Техническое поражение" to "Соединение не было восстановлено"
        myScore > oppScore -> "Победа!" to null
        myScore < oppScore -> "Поражение" to null
        else -> "Ничья!" to null
    }

    val iAmReady = me?.rematchReady == true
    val oppReady = opponent?.rematchReady == true
    val opponentConnected = opponent?.connected == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Матч #${room?.matchNumber ?: 1}: $title",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )

        subtitle?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("${me?.name ?: "Вы"}: $myScore очков (попаданий: ${me?.hits ?: 0}, промахов: ${me?.misses ?: 0})")
                HorizontalDivider()
                Text("${opponent?.name ?: "Соперник"}: $oppScore очков (попаданий: ${opponent?.hits ?: 0}, промахов: ${opponent?.misses ?: 0})")
            }
        }

        if (oppReady && !iAmReady) {
            Text(
                text = "${opponent.name} предлагает реванш!",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }

        Button(
            onClick = onRematch,
            enabled = !iAmReady && opponentConnected,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                when {
                    !opponentConnected -> "Соперник вышел из комнаты"
                    iAmReady -> "Ожидание соперника..."
                    else -> "Реванш (смена первого хода)"
                }
            )
        }

        OutlinedButton(
            onClick = onBackToLobby,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("В лобби дуэли")
        }
    }
}


@Composable
private fun DuelAbortedSection(
    errorMessage: String?,
    onBackToLobby: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Матч прерван",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.error
        )
        Text(errorMessage ?: "Соединение с соперником потеряно.")
        Button(onClick = onBackToLobby) {
            Text("Вернуться в лобби")
        }
    }
}

@Composable
private fun ConnectionPauseOverlay(state: DuelUiState) {
    val message: Pair<String, String>? = when {
        state.isSelfDisconnected ->
            "Потеряно соединение" to "Восстановление связи с сервером..."
        state.opponentReconnectSecondsLeft > 0 ->
            "Соперник потерял сеть" to "Ожидание возврата: ${state.opponentReconnectSecondsLeft} сек."
        state.countdownSeconds > 0 ->
            "Приготовьтесь!" to "${state.countdownSeconds}"
        else -> null
    }

    if (message != null) {
        Surface(
            color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = message.first,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Text(
                    text = message.second,
                    style = if (state.countdownSeconds > 0)
                        MaterialTheme.typography.displayLarge
                    else
                        MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }
}
