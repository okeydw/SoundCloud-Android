package com.scd.android

internal fun crossfadeGain(fraction: Float, curve: String): Float {
    val x = fraction.coerceIn(0f, 1f)
    return when (curve) {
        "linear" -> x
        "smooth" -> x * x * (3f - 2f * x)
        else -> kotlin.math.sin(x * kotlin.math.PI / 2).toFloat()
    }
}
