package com.aistudio.bravova.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Code128Test {
    @Test fun everyPatternHasElevenModulesExceptStop() {
        Code128.PATTERNS.dropLast(1).forEachIndexed { i, p -> assertEquals("símbolo $i", 11, p.sumOf { it.digitToInt() }) }
        assertEquals(13, Code128.PATTERNS.last().sumOf { it.digitToInt() })
        assertEquals(107, Code128.PATTERNS.size)
    }

    @Test fun checksumMatchesKnownExample() {
        // "PJJ123C": 104 + 1·48 + 2·42 + 3·42 + 4·17 + 5·18 + 6·19 + 7·35 = 879; 879 mod 103 = 55
        val s = Code128.symbols("PJJ123C")
        assertEquals(104, s.first())
        assertEquals(106, s.last())
        assertEquals(55, s[s.size - 2])
    }

    @Test fun widthsAlternateAndAddUp() {
        val text = "BRV-12345"
        val modules = 11 * (text.length + 2) + 13
        assertEquals(modules, Code128.widths(text).sum())
        assertEquals(modules + 2 * Code128.QUIET, Code128.totalModules(text))
    }

    @Test fun rejectsTextOutsideSetB() {
        assertFalse(Code128.canEncode(""))
        assertFalse(Code128.canEncode("ñ123"))
        assertTrue(Code128.canEncode("ABC-123"))
    }
}
