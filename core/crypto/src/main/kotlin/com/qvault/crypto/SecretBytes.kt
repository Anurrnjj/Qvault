package com.qvault.crypto

import java.security.MessageDigest
import java.util.Arrays

/**
 * Memory-hygiene wrapper for sensitive cryptographic key material.
 * Callers must [close] this object when finished so underlying key bytes are zeroized.
 */
class SecretBytes(private val raw: ByteArray) : AutoCloseable {
    @Volatile
    private var cleared = false

    val size: Int
        get() {
            checkNotCleared()
            return raw.size
        }

    /**
     * Executes [block] with direct access to the internal bytes without creating unnecessary copies.
     */
    inline fun <T> useBytes(block: (ByteArray) -> T): T {
        return block(unsafeAccess())
    }

    @PublishedApi
    internal fun unsafeAccess(): ByteArray {
        checkNotCleared()
        return raw
    }

    /**
     * Returns a defensive copy; caller is responsible for zeroing the returned array.
     */
    fun copyBytes(): ByteArray {
        checkNotCleared()
        return raw.copyOf()
    }

    fun constantTimeEquals(other: SecretBytes): Boolean {
        checkNotCleared()
        other.checkNotCleared()
        return MessageDigest.isEqual(raw, other.raw)
    }

    fun isCleared(): Boolean = cleared

    override fun close() {
        if (!cleared) {
            Arrays.fill(raw, 0.toByte())
            cleared = true
        }
    }

    private fun checkNotCleared() {
        check(!cleared) { "Attempted to access cleared SecretBytes" }
    }

    override fun toString(): String = "SecretBytes(size=${if (cleared) 0 else raw.size}, cleared=$cleared)"

    companion object {
        fun zeroize(vararg arrays: ByteArray?) {
            for (arr in arrays) {
                if (arr != null) {
                    Arrays.fill(arr, 0.toByte())
                }
            }
        }

        fun zeroize(chars: CharArray?) {
            if (chars != null) {
                Arrays.fill(chars, '\u0000')
            }
        }
    }
}
