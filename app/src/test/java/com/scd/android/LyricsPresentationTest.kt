package com.scd.android

import org.junit.Assert.*
import org.junit.Test

class LyricsPresentationTest {
    @Test fun repeatedEnhancedLinesPreserveWordTimingAndOffset() {
        val lines = parseLrc("[offset:100]\n[00:01][00:05]<00:01>Hello <00:02>again")
        assertEquals(listOf("Hello again", "Hello again"), lines.map { it.text })
        assertEquals(6, lines[0].highlightEnd(901, 4900, emptyList()))
        assertEquals(6, lines[1].highlightEnd(5000, 7000, emptyList()))
        assertEquals(11, lines[1].highlightEnd(5900, 7000, emptyList()))
    }
}
