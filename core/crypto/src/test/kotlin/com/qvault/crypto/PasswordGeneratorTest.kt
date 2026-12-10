package com.qvault.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordGeneratorTest {
    @Test
    fun `generated password meets length and character pool constraints`() {
        val opts = PasswordOptions(
            length = 24,
            includeUppercase = true,
            includeLowercase = true,
            includeDigits = true,
            includeSymbols = true,
            excludeAmbiguous = true,
        )
        val pwd = PasswordGenerator.generate(opts)
        assertEquals(24, pwd.length)
        assertTrue(pwd.any { it.isUpperCase() })
        assertTrue(pwd.any { it.isLowerCase() })
        assertTrue(pwd.any { it.isDigit() })
        assertTrue(pwd.any { !it.isLetterOrDigit() })
        assertTrue(pwd.none { it in "Il1O0|" })

        val analysis = PasswordGenerator.analyze(pwd)
        assertTrue("Expected >= 100 bits entropy, got ${analysis.entropyBits}", analysis.entropyBits >= 100.0)
        assertEquals(PasswordStrength.QUANTUM_GRADE, analysis.strength)
    }
}
