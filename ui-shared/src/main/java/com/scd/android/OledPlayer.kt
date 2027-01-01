package com.scd.android

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay

data class OledPlayerState(
    val idleDimmed: Boolean,
    val shiftXdp: Int,
    val shiftYdp: Int,
    val onTouch: () -> Unit,
)

@Composable
fun rememberOledPlayerState(active: Boolean): OledPlayerState {
    var touchSeq by remember { mutableIntStateOf(0) }
    var idleDimmed by remember { mutableStateOf(false) }
    var shiftStep by remember { mutableIntStateOf(0) }
    val idleEnabled = Prefs.oledIdleDim
    val shiftEnabled = Prefs.oledPixelShift

    LaunchedEffect(active, idleEnabled, touchSeq) {
        idleDimmed = false
        if (!active || !idleEnabled) return@LaunchedEffect
        delay(OledGuard.IDLE_DIM_MS)
        idleDimmed = true
    }

    LaunchedEffect(active, shiftEnabled) {
        shiftStep = 0
        if (!active || !shiftEnabled) return@LaunchedEffect
        while (true) {
            delay(OledGuard.SHIFT_INTERVAL_MS)
            shiftStep++
        }
    }

    val (sx, sy) = if (shiftEnabled) OledGuard.shiftDp(shiftStep) else (0 to 0)
    return OledPlayerState(
        idleDimmed = idleEnabled && idleDimmed,
        shiftXdp = sx,
        shiftYdp = sy,
        onTouch = {
            if (idleEnabled) touchSeq++
        },
    )
}

fun Modifier.oledTouchReset(onTouch: () -> Unit): Modifier = pointerInput(onTouch) {
    awaitEachGesture {
        awaitPointerEvent(PointerEventPass.Initial)
        onTouch()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
        } while (event.changes.any { it.pressed })
    }
}
