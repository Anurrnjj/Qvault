package com.qvault.crypto

import kotlinx.serialization.Serializable
import org.bouncycastle.crypto.digests.SHA3Digest
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.HKDFParameters
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets

@Serializable
data class Argon2Config(
    val memoryKiB: Int = 65_536, // 64 MiB
    val iterations: Int = 3,
    val parallelism: Int = 4,
    val hashLengthBytes: Int = 32,
)

/**
 * Abstraction for Argon2id so Android can use native C (`argon2kt`) while JVM tests
 * can use Bouncy Castle's pure-Java implementation cleanly.
 */
interface KeyDerivationEngine {
    fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        config: Argon2Config = Argon2Config(),
    ): SecretBytes
}

/**
 * Pure JVM Argon2id implementation backed by Bouncy Castle.
 * Used as default for JVM unit tests and fallback if native Argon2 is unavailable.
 */
class BouncyCastleArgon2Engine : KeyDerivationEngine {
    override fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        config: Argon2Config,
    ): SecretBytes {
        require(salt.size >= 16) { "Argon2id salt must be at least 16 bytes" }
        val passwordBytes = charArrayToUtf8Bytes(password)
        val output = ByteArray(config.hashLengthBytes)
        try {
            val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(salt)
                .withMemoryAsKB(config.memoryKiB)
                .withIterations(config.iterations)
                .withParallelism(config.parallelism)
                .build()
            val generator = Argon2BytesGenerator()
            generator.init(params)
            generator.generateBytes(passwordBytes, output, 0, output.size)
            return SecretBytes(output)
        } finally {
            SecretBytes.zeroize(passwordBytes)
        }
    }

    companion object {
        fun charArrayToUtf8Bytes(chars: CharArray): ByteArray {
            val byteBuffer: ByteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
            val bytes = ByteArray(byteBuffer.remaining())
            byteBuffer.get(bytes)
            if (byteBuffer.hasArray()) {
                SecretBytes.zeroize(byteBuffer.array())
            }
            return bytes
        }
    }
}

/**
 * Quantum-resistant HKDF using SHA3-512 for domain-separated key expansion and hybrid combiners.
 */
object HkdfSha3 {
    fun derive(
        ikm: ByteArray,
        salt: ByteArray?,
        info: ByteArray,
        outputLength: Int = 32,
    ): ByteArray {
        require(outputLength > 0) { "outputLength must be positive" }
        val generator = HKDFBytesGenerator(SHA3Digest(512))
        generator.init(HKDFParameters(ikm, salt, info))
        val out = ByteArray(outputLength)
        generator.generateBytes(out, 0, outputLength)
        return out
    }

    fun deriveSecret(
        ikm: SecretBytes,
        salt: ByteArray?,
        info: String,
        outputLength: Int = 32,
    ): SecretBytes {
        val infoBytes = info.toByteArray(StandardCharsets.UTF_8)
        return ikm.useBytes { raw ->
            SecretBytes(derive(raw, salt, infoBytes, outputLength))
        }
    }

    fun sha3_512(vararg parts: ByteArray): ByteArray {
        val digest = SHA3Digest(512)
        for (part in parts) {
            digest.update(part, 0, part.size)
        }
        val out = ByteArray(digest.digestSize)
        digest.doFinal(out, 0)
        return out
    }
}
