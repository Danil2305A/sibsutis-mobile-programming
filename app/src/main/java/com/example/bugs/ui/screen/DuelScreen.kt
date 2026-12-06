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
            roomCode = state.roomCode,
            gameViewModel = gameViewModel,
            onSurrender = { duelViewModel.leaveOrAbortDuel(gameViewModel) }
        )
        DuelPhase.OPPONENT_TURN -> DuelOpponentTurnSection(
            state = state,
            onAbort = { duelViewModel.leaveOrAbortDuel(gameViewModel) }
        )
        DuelPhase.FINISHED -> DuelFinishedSection(
            state = state,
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
    roomCode: String,
    gameViewModel: GameViewModel,
    onSurrender: () -> Unit
) {
    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dt = ((now - lastNanos) / 1_000_000_000f) * 60f
                    gameViewModel.updatePositions(dt)
                }
                lastNanos = now
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(0.5.seconds)
            gameViewModel.spawnBug()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1.seconds)
            gameViewModel.tick()
        }
    }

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
                Text("ВАШ ХОД (Комната #$roomCode)", fontWeight = FontWeight.Bold)
                TextButton(onClick = onSurrender) {
                    Text("Сдаться")
                }
            }
        }
        Box(modifier = Modifier.weight(1f)) {
            GameField(viewModel = gameViewModel, showGameOverDialog = false)
        }
    }
}

@Composable
private fun DuelOpponentTurnSection(
    state: DuelUiState,
    onAbort: () -> Unit
) {
    val room = state.room
    val opponent = if (state.isHost) room?.guest else room?.host
    val liveField = room?.liveField ?: DuelFieldSnapshot()

    val context = LocalContext.current
    val bugImages = remember {
        BugType.entries.associateWith {
            ImageBitmap.imageResource(context.resources, it.imageRes)
        }
    }
    val bonusImage = remember {
        ImageBitmap.imageResource(context.resources, R.drawable.bonus_tilt)
    }

    var prevBugs by remember { mutableStateOf<Map<Long, DuelBugSnapshot>>(emptyMap()) }
    var currBugs by remember { mutableStateOf<Map<Long, DuelBugSnapshot>>(emptyMap()) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(liveField.timestamp) {
        if (liveField.timestamp == 0L) return@LaunchedEffect
        val currentT = progress.value
        prevBugs = currBugs.mapValues { (id, target) ->
            val start = prevBugs[id] ?: target
            val deltaAngle = ((target.angle - start.angle + 540f) % 360f) - 180f
            target.copy(
                x = start.x + (target.x - start.x) * currentT,
                y = start.y + (target.y - start.y) * currentT,
                angle = start.angle + deltaAngle * currentT
            )
        }
        currBugs = liveField.bugs.associateBy { it.id }
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 140, easing = LinearEasing)
        )
    }

    val t = progress.value

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Ходит: ${opponent?.name ?: "Соперник"}",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Счёт: ${opponent?.score ?: 0} | Время: ${opponent?.timeLeft ?: 0}с",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                TextButton(onClick = onAbort) {
                    Text("Прервать")
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            val scaleX = constraints.maxWidth.toFloat() / liveField.fieldWidth.coerceAtLeast(1f)
            val scaleY = constraints.maxHeight.toFloat() / liveField.fieldHeight.coerceAtLeast(1f)
            val scale = minOf(scaleX, scaleY)

            val canvasWidthDp = with(LocalDensity.current) { (liveField.fieldWidth * scale).toDp() }
            val canvasHeightDp = with(LocalDensity.current) { (liveField.fieldHeight * scale).toDp() }

            Canvas(
                modifier = Modifier
                    .size(width = canvasWidthDp, height = canvasHeightDp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                currBugs.values.forEach { target ->
                    val start = prevBugs[target.id] ?: target
                    val interpX = start.x + (target.x - start.x) * t
                    val interpY = start.y + (target.y - start.y) * t
                    val deltaAngle = ((target.angle - start.angle + 540f) % 360f) - 180f
                    val interpAngle = start.angle + deltaAngle * t

                    val type = runCatching { BugType.valueOf(target.typename) }
                        .getOrDefault(BugType.NORMAL)
                    val half = type.size / 2f
                    val centerX = (interpX + half) * scale
                    val centerY = (interpY + half) * scale
                    val sizePx = type.size * scale
                    val halfPx = sizePx / 2f

                    withTransform({
                        translate(left = centerX, top = centerY)
                        rotate(degrees = interpAngle, pivot = Offset.Zero)
                    }) {
                        drawImage(
                            image = bugImages.getValue(type),
                            dstOffset = IntOffset((-halfPx).toInt(), (-halfPx).toInt()),
                            dstSize = IntSize(sizePx.toInt(), sizePx.toInt())
                        )
                    }
                }

                if (liveField.bonusVisible) {
                    val bonusSize = 120f
                    val centerX = (liveField.bonusX + bonusSize / 2f) * scale
                    val centerY = (liveField.bonusY + bonusSize / 2f) * scale
                    val sizePx = bonusSize * scale
                    val halfPx = sizePx / 2f

                    withTransform({
                        translate(left = centerX, top = centerY)
                        rotate(degrees = -25f, pivot = Offset.Zero)
                    }) {
                        drawImage(
                            image = bonusImage,
                            dstOffset = IntOffset((-halfPx).toInt(), (-halfPx).toInt()),
                            dstSize = IntSize(sizePx.toInt(), sizePx.toInt())
                        )
                    }
                }
            }
        }
    }
}


@Composable
private fun DuelFinishedSection(
    state: DuelUiState,
    onBackToLobby: () -> Unit
) {
    val room = state.room
    val me = if (state.isHost) room?.host else room?.guest
    val opponent = if (state.isHost) room?.guest else room?.host

    val myScore = me?.score ?: 0
    val oppScore = opponent?.score ?: 0
    val title = when {
        myScore > oppScore -> "Победа!"
        myScore < oppScore -> "Поражение"
        else -> "Ничья!"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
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
        Button(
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
