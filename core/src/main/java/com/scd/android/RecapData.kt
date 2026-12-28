package com.scd.android

import kotlin.math.roundToInt

internal fun recapYear(year: Int, month: Int, day: Int): Int? = if (month == 12 && day in 1..31) year else null

fun currentRecapYear(): Int? = java.util.Calendar.getInstance().run {
    recapYear(get(java.util.Calendar.YEAR), get(java.util.Calendar.MONTH) + 1, get(java.util.Calendar.DAY_OF_MONTH))
}

data class RecapRhythm(val kind: Int, val percent: Int, val day: Int, val hour: Int)

fun recapRhythm(cells: List<RhythmCell>): RecapRhythm? {
    val days = LongArray(7)
    val hours = LongArray(24)
    val periods = LongArray(4)
    for (cell in cells) {
        if (cell.weekday !in 0..7 || cell.hour !in hours.indices || cell.plays <= 0) continue
        days[if (cell.weekday == 0) 6 else cell.weekday - 1] += cell.plays
        hours[cell.hour] += cell.plays
        periods[when (cell.hour) { in 0..4 -> 0; in 5..11 -> 1; in 12..17 -> 2; else -> 3 }] += cell.plays
    }
    val total = periods.sum()
    if (total == 0L) return null
    val kind = periods.indices.maxBy { periods[it] }
    return RecapRhythm(kind, (100.0 * periods[kind] / total).roundToInt(), days.indices.maxBy { days[it] }, hours.indices.maxBy { hours[it] })
}

