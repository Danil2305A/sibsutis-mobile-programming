package com.example.bugs.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import com.example.bugs.viewmodel.GameViewModel
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

private object GameLoopConfig {
    const val NANOS_IN_SECOND = 1_000_000_000f
    const val TARGET_FPS = 60f
    val SpawnInterval = 0.5.seconds
    val TickInterval = 1.seconds
}

@Composable
fun GameLoopEffect(
    viewModel: GameViewModel,
    isRunning: Boolean = true,
) {
    if (!isRunning) return

    LaunchedEffect(viewModel) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    val dtSeconds = (now - lastNanos) / GameLoopConfig.NANOS_IN_SECOND
                    val dt = dtSeconds * GameLoopConfig.TARGET_FPS
                    viewModel.updatePositions(dt)
                }
                lastNanos = now
            }
        }
    }

    LaunchedEffect(viewModel) {
        while (true) {
            delay(GameLoopConfig.SpawnInterval)
            viewModel.spawnBug()
        }
    }

    LaunchedEffect(viewModel) {
        while (true) {
            delay(GameLoopConfig.TickInterval)
            viewModel.tick()
        }
    }
}