package com.example.bugs.data.model

import androidx.annotation.DrawableRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.atan2

class Bug(
    val id: Long,
    x: Float,
    y: Float,
    var velocityX: Float,
    var velocityY: Float,
    val type: BugType
) {
    var x by mutableFloatStateOf(x)
    var y by mutableFloatStateOf(y)

    val size: Float get() = type.size
    val scoreValue: Int get() = type.score

    @get:DrawableRes
    val imageRes: Int get() = type.imageRes

    var angle: Float = computeAngle(velocityX, velocityY)
        private set

    fun updateAngle(deltaX: Float, deltaY: Float) {
        val distSq = deltaX * deltaX + deltaY * deltaY
        if (distSq > MIN_DISPLACEMENT_SQ) {
            angle = computeAngle(deltaX, deltaY)
        }
    }

    fun move(dt: Float) {
        x += velocityX * dt
        y += velocityY * dt

        updateAngle(velocityX * dt, velocityY * dt)
    }

    fun handleBoundsCollision(
        fieldWidth: Float,
        fieldHeight: Float
    ) {
        val maxX = (fieldWidth - size).coerceAtLeast(0f)
        val maxY = (fieldHeight - size).coerceAtLeast(0f)

        if (x <= 0f) {
            x = 0f
            if (velocityX < 0f) velocityX = -velocityX
        } else if (x >= maxX) {
            x = maxX
            if (velocityX > 0f) velocityX = -velocityX
        }

        if (y <= 0f) {
            y = 0f
            if (velocityY < 0f) velocityY = -velocityY
        } else if (y >= maxY) {
            y = maxY
            if (velocityY > 0f) velocityY = -velocityY
        }
    }


    companion object {
        const val FIELD_HEIGHT = 1000f
        const val BASE_SPEED = 1f

        private const val MIN_DISPLACEMENT_SQ = 0.04f

        private fun computeAngle(dx: Float, dy: Float): Float =
            Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
    }
}