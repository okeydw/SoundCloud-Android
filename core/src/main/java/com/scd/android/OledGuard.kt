package com.scd.android

object OledGuard {
    const val IDLE_DIM_MS = 25_000L
    const val SHIFT_INTERVAL_MS = 60_000L
    const val IDLE_SECONDARY_ALPHA = 0.22f
    const val IDLE_PRIMARY_ALPHA = 0.78f

    private val OFFSETS = arrayOf(
        0 to 0,
        2 to 0,
        3 to 2,
        1 to 3,
        -2 to 3,
        -3 to 1,
        -2 to -2,
        0 to -3,
        2 to -2,
        3 to -1,
        1 to 2,
        -1 to -1,
    )

    fun shiftDp(step: Int): Pair<Int, Int> {
        if (step <= 0) return 0 to 0
        return OFFSETS[step % OFFSETS.size]
    }

    fun pureBlackActive(dark: Boolean, oledPureBlack: Boolean): Boolean = dark && oledPureBlack
}
