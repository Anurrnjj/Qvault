package com.qvault.app.security

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import com.qvault.crypto.Argon2Config
import com.qvault.crypto.BouncyCastleArgon2Engine
import com.qvault.crypto.KeyDerivationEngine
import com.qvault.crypto.SecretBytes

/**
 * Native C Argon2id implementation via `argon2kt` (with Android 15 16 KB page support),
 * falling back cleanly to Bouncy Castle Argon2id if native loading fails on an exotic ABI.
 */
class AndroidArgon2Engine : KeyDerivationEngine {
    private val fallback = BouncyCastleArgon2Engine()

    override fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        config: Argon2Config,
    ): SecretBytes {
        val passwordBytes = BouncyCastleArgon2Engine.charArrayToUtf8Bytes(password)
        return try {
            val argon2Kt = Argon2Kt()
            val result = argon2Kt.hash(
                mode = Argon2Mode.ARGON2_ID,
                password = passwordBytes,
                salt = salt,
                tCostInIterations = config.iterations,
                mCostInKibibyte = config.memoryKiB,
                parallelism = config.parallelism,
                hashLengthInBytes = config.hashLengthBytes,
                version = Argon2Version.V13,
            )
            SecretBytes(result.rawHashAsByteArray())
        } catch (_: UnsatisfiedLinkError) {
            fallback.deriveKey(password, salt, config)
        } finally {
            SecretBytes.zeroize(passwordBytes)
        }
    }
}
