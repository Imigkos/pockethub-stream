package com.pockethub.launcher.platform

/** One shelf move per press, with hysteresis for noisy analog triggers. */
internal class ShelfTriggers {
    private var left = false
    private var right = false
    private var analogLeft = 0f
    private var analogRight = 0f
    private var buttonLeft = false
    private var buttonRight = false
    fun update(leftValue: Float, rightValue: Float): Int {
        analogLeft = if (leftValue.isFinite()) leftValue.coerceIn(0f, 1f) else 0f
        analogRight = if (rightValue.isFinite()) rightValue.coerceIn(0f, 1f) else 0f
        return evaluate()
    }
    fun button(direction: Int, down: Boolean): Int {
        if (direction < 0) buttonLeft = down else buttonRight = down
        return evaluate()
    }
    private fun evaluate(): Int {
        val leftValue = if (buttonLeft) 1f else analogLeft
        val rightValue = if (buttonRight) 1f else analogRight
        val nextLeft = if (left) leftValue > 0.25f else leftValue >= 0.65f
        val nextRight = if (right) rightValue > 0.25f else rightValue >= 0.65f
        val previousLeft = left; val previousRight = right
        left = nextLeft; right = nextRight
        if (nextLeft && nextRight) return 0
        return when {
            nextLeft && !previousLeft -> -1
            nextRight && !previousRight -> 1
            else -> 0
        }
    }
}
