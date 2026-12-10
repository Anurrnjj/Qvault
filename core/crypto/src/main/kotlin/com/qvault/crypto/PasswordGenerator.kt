package com.qvault.crypto

import java.security.SecureRandom
import kotlin.math.log2

data class PasswordOptions(
    val length: Int = 20,
    val includeUppercase: Boolean = true,
    val includeLowercase: Boolean = true,
    val includeDigits: Boolean = true,
    val includeSymbols: Boolean = true,
    val excludeAmbiguous: Boolean = false,
)

enum class PasswordStrength(val label: String) {
    VERY_WEAK("Very Weak"),
    WEAK("Weak"),
    FAIR("Fair"),
    STRONG("Strong"),
    QUANTUM_GRADE("Quantum-Grade"),
}

data class PasswordAnalysis(
    val entropyBits: Double,
    val strength: PasswordStrength,
)

/**
 * Unbiased cryptographically secure password generator & entropy estimator.
 */
object PasswordGenerator {
    private val random = SecureRandom()

    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#\$%^&*()-_=+[]{}|;:,.<>?"
    private const val AMBIGUOUS = "Il1O0|"

    fun generate(options: PasswordOptions = PasswordOptions()): String {
        require(options.length in 8..128) { "Password length must be between 8 and 128" }

        fun filter(chars: String): String =
            if (options.excludeAmbiguous) chars.filterNot { it in AMBIGUOUS } else chars

        val pools = mutableListOf<String>()
        if (options.includeUppercase) pools += filter(UPPER)
        if (options.includeLowercase) pools += filter(LOWER)
        if (options.includeDigits) pools += filter(DIGITS)
        if (options.includeSymbols) pools += filter(SYMBOLS)
        require(pools.isNotEmpty()) { "At least one character pool must be enabled" }

        val allChars = pools.joinToString("")
        val result = CharArray(options.length)

        // Guarantee at least one character from each selected pool
        for (i in pools.indices) {
            if (i < options.length) {
                result[i] = pools[i][random.nextInt(pools[i].length)]
            }
        }
        for (i in pools.size until options.length) {
            result[i] = allChars[random.nextInt(allChars.length)]
        }

        // Fisher-Yates shuffle using SecureRandom
        for (i in result.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val tmp = result[i]
            result[i] = result[j]
            result[j] = tmp
        }

        return String(result)
    }

    fun analyze(password: String): PasswordAnalysis {
        if (password.isEmpty()) return PasswordAnalysis(0.0, PasswordStrength.VERY_WEAK)

        var poolSize = 0
        if (password.any { it.isLowerCase() }) poolSize += 26
        if (password.any { it.isUpperCase() }) poolSize += 26
        if (password.any { it.isDigit() }) poolSize += 10
        if (password.any { !it.isLetterOrDigit() }) poolSize += 32
        if (poolSize == 0) poolSize = 26

        // Penalize heavily repeated characters
        val uniqueRatio = password.toSet().size.toDouble() / password.length.toDouble()
        val effectiveLength = password.length * (0.5 + 0.5 * uniqueRatio)
        val entropy = effectiveLength * log2(poolSize.toDouble())

        val strength = when {
            entropy < 36.0 -> PasswordStrength.VERY_WEAK
            entropy < 56.0 -> PasswordStrength.WEAK
            entropy < 75.0 -> PasswordStrength.FAIR
            entropy < 100.0 -> PasswordStrength.STRONG
            else -> PasswordStrength.QUANTUM_GRADE
        }
        return PasswordAnalysis(entropy, strength)
    }
}
