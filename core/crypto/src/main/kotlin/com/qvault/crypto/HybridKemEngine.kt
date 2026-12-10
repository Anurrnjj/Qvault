package com.qvault.crypto

import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.generators.MLKEMKeyPairGenerator
import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
import org.bouncycastle.crypto.kems.MLKEMExtractor
import org.bouncycastle.crypto.kems.MLKEMGenerator
import org.bouncycastle.crypto.params.MLKEMKeyGenerationParameters
import org.bouncycastle.crypto.params.MLKEMParameters
import org.bouncycastle.crypto.params.MLKEMPrivateKeyParameters
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters
import org.bouncycastle.crypto.params.X25519KeyGenerationParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

data class HybridKemPublicKey(
    val mlKemPublicKey: ByteArray,   // 1568 bytes (ML-KEM-1024)
    val x25519PublicKey: ByteArray,  // 32 bytes
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HybridKemPublicKey) return false
        return mlKemPublicKey.contentEquals(other.mlKemPublicKey) &&
            x25519PublicKey.contentEquals(other.x25519PublicKey)
    }

    override fun hashCode(): Int = 31 * mlKemPublicKey.contentHashCode() + x25519PublicKey.contentHashCode()
}

class HybridKemPrivateKey(
    val mlKemPrivateKey: SecretBytes,
    val x25519PrivateKey: SecretBytes,
) : AutoCloseable {
    override fun close() {
        mlKemPrivateKey.close()
        x25519PrivateKey.close()
    }
}

class HybridKemKeyPair(
    val publicKey: HybridKemPublicKey,
    val privateKey: HybridKemPrivateKey,
) : AutoCloseable {
    override fun close() = privateKey.close()
}

data class HybridKemCiphertext(
    val mlKemCiphertext: ByteArray,    // 1568 bytes (ML-KEM-1024)
    val x25519EphemeralPub: ByteArray, // 32 bytes
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HybridKemCiphertext) return false
        return mlKemCiphertext.contentEquals(other.mlKemCiphertext) &&
            x25519EphemeralPub.contentEquals(other.x25519EphemeralPub)
    }

    override fun hashCode(): Int = 31 * mlKemCiphertext.contentHashCode() + x25519EphemeralPub.contentHashCode()
}

class HybridEncapsulationResult(
    val ciphertext: HybridKemCiphertext,
    val sharedSecret: SecretBytes,
) : AutoCloseable {
    override fun close() = sharedSecret.close()
}

/**
 * Hybrid Post-Quantum Key Encapsulation Mechanism combining:
 * - **ML-KEM-1024** (NIST FIPS 203, Security Category 5)
 * - **X25519** (RFC 7748 elliptic-curve Diffie-Hellman)
 *
 * Combined via transcript-bound **HKDF-SHA3-512** (following NIST SP 800-227 guidance):
 * `SS = HKDF-SHA3-512(ikm = ss_mlkem || ss_x25519, salt = "QVault-HybridKEM-v1", info = ct_mlkem || eph_x25519 || pub_x25519 || context)`
 *
 * Security holds as long as *either* ML-KEM-1024 or X25519 remains unbroken.
 */
class HybridKemEngine(
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val kemParams = MLKEMParameters.ml_kem_1024

    fun generateKeyPair(): HybridKemKeyPair {
        val mlKemGen = MLKEMKeyPairGenerator().apply {
            init(MLKEMKeyGenerationParameters(secureRandom, kemParams))
        }
        val mlKemPair = mlKemGen.generateKeyPair()
        val mlKemPub = (mlKemPair.public as MLKEMPublicKeyParameters).encoded
        val mlKemPriv = (mlKemPair.private as MLKEMPrivateKeyParameters).encoded

        val x25519Gen = X25519KeyPairGenerator().apply {
            init(X25519KeyGenerationParameters(secureRandom))
        }
        val x25519Pair = x25519Gen.generateKeyPair()
        val x25519Pub = (x25519Pair.public as X25519PublicKeyParameters).encoded
        val x25519Priv = (x25519Pair.private as X25519PrivateKeyParameters).encoded

        return HybridKemKeyPair(
            publicKey = HybridKemPublicKey(mlKemPub, x25519Pub),
            privateKey = HybridKemPrivateKey(SecretBytes(mlKemPriv), SecretBytes(x25519Priv)),
        )
    }

    /**
     * Deterministically derives a Hybrid KEM keypair from a 32-byte recovery seed.
     * Used so a Quantum Recovery Kit can reconstruct backup decryption keys on a brand-new device.
     */
    fun deriveDeterministicKeyPair(seed32: SecretBytes): HybridKemKeyPair {
        require(seed32.size == 32) { "Recovery seed must be 32 bytes" }
        val mlKemSeed = HkdfSha3.deriveSecret(seed32, DOMAIN_SALT, "QVault-Deterministic-MLKEM1024", 64)
        val x25519Seed = HkdfSha3.deriveSecret(seed32, DOMAIN_SALT, "QVault-Deterministic-X25519", 32)
        try {
            val drbg = DeterministicSha3Random(mlKemSeed.copyBytes())
            val mlKemGen = MLKEMKeyPairGenerator().apply {
                init(MLKEMKeyGenerationParameters(drbg, kemParams))
            }
            val mlKemPair = mlKemGen.generateKeyPair()
            val mlKemPub = (mlKemPair.public as MLKEMPublicKeyParameters).encoded
            val mlKemPriv = (mlKemPair.private as MLKEMPrivateKeyParameters).encoded

            val xPrivParams = x25519Seed.useBytes { X25519PrivateKeyParameters(it, 0) }
            val xPubParams = xPrivParams.generatePublicKey()

            return HybridKemKeyPair(
                publicKey = HybridKemPublicKey(mlKemPub, xPubParams.encoded),
                privateKey = HybridKemPrivateKey(SecretBytes(mlKemPriv), SecretBytes(xPrivParams.encoded)),
            )
        } finally {
            mlKemSeed.close()
            x25519Seed.close()
        }
    }

    fun encapsulate(
        recipientPublicKey: HybridKemPublicKey,
        context: String = DEFAULT_CONTEXT,
    ): HybridEncapsulationResult {
        val mlKemPubParams = MLKEMPublicKeyParameters(kemParams, recipientPublicKey.mlKemPublicKey)
        val kemGen = MLKEMGenerator(secureRandom)
        val encap = kemGen.generateEncapsulated(mlKemPubParams)
        val mlKemCt = encap.encapsulation
        val mlKemSs = encap.secret

        // Ephemeral X25519 exchange
        val x25519Gen = X25519KeyPairGenerator().apply {
            init(X25519KeyGenerationParameters(secureRandom))
        }
        val ephemeralPair = x25519Gen.generateKeyPair()
        val ephPriv = ephemeralPair.private as X25519PrivateKeyParameters
        val ephPubBytes = (ephemeralPair.public as X25519PublicKeyParameters).encoded

        val recipientXPub = X25519PublicKeyParameters(recipientPublicKey.x25519PublicKey, 0)
        val agreement = X25519Agreement()
        agreement.init(ephPriv)
        val x25519Ss = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(recipientXPub, x25519Ss, 0)

        try {
            val combined = combineSecrets(
                mlKemSs = mlKemSs,
                x25519Ss = x25519Ss,
                mlKemCt = mlKemCt,
                x25519EphPub = ephPubBytes,
                x25519RecipientPub = recipientPublicKey.x25519PublicKey,
                context = context,
            )
            return HybridEncapsulationResult(
                ciphertext = HybridKemCiphertext(mlKemCt, ephPubBytes),
                sharedSecret = SecretBytes(combined),
            )
        } finally {
            SecretBytes.zeroize(mlKemSs, x25519Ss)
        }
    }

    fun decapsulate(
        privateKey: HybridKemPrivateKey,
        publicKey: HybridKemPublicKey,
        ciphertext: HybridKemCiphertext,
        context: String = DEFAULT_CONTEXT,
    ): SecretBytes {
        val mlKemPrivParams = privateKey.mlKemPrivateKey.useBytes {
            MLKEMPrivateKeyParameters(kemParams, it)
        }
        val extractor = MLKEMExtractor(mlKemPrivParams)
        val mlKemSs = extractor.extractSecret(ciphertext.mlKemCiphertext)

        val x25519PrivParams = privateKey.x25519PrivateKey.useBytes {
            X25519PrivateKeyParameters(it, 0)
        }
        val ephPubParams = X25519PublicKeyParameters(ciphertext.x25519EphemeralPub, 0)
        val agreement = X25519Agreement()
        agreement.init(x25519PrivParams)
        val x25519Ss = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(ephPubParams, x25519Ss, 0)

        try {
            val combined = combineSecrets(
                mlKemSs = mlKemSs,
                x25519Ss = x25519Ss,
                mlKemCt = ciphertext.mlKemCiphertext,
                x25519EphPub = ciphertext.x25519EphemeralPub,
                x25519RecipientPub = publicKey.x25519PublicKey,
                context = context,
            )
            return SecretBytes(combined)
        } finally {
            SecretBytes.zeroize(mlKemSs, x25519Ss)
        }
    }

    private fun combineSecrets(
        mlKemSs: ByteArray,
        x25519Ss: ByteArray,
        mlKemCt: ByteArray,
        x25519EphPub: ByteArray,
        x25519RecipientPub: ByteArray,
        context: String,
    ): ByteArray {
        val ikm = ByteArray(mlKemSs.size + x25519Ss.size)
        System.arraycopy(mlKemSs, 0, ikm, 0, mlKemSs.size)
        System.arraycopy(x25519Ss, 0, ikm, mlKemSs.size, x25519Ss.size)

        val transcriptHash = HkdfSha3.sha3_512(
            mlKemCt,
            x25519EphPub,
            x25519RecipientPub,
            context.toByteArray(StandardCharsets.UTF_8),
        )
        return try {
            HkdfSha3.derive(
                ikm = ikm,
                salt = DOMAIN_SALT,
                info = transcriptHash,
                outputLength = 32,
            )
        } finally {
            SecretBytes.zeroize(ikm)
        }
    }

    /**
     * Deterministic SHA3-512 counter DRBG strictly for reconstructing ML-KEM keypairs from a recovery seed.
     */
    private class DeterministicSha3Random(private val seed: ByteArray) : SecureRandom() {
        private var counter = 0L

        override fun nextBytes(bytes: ByteArray) {
            var offset = 0
            while (offset < bytes.size) {
                val counterBytes = ByteArray(8) { i -> ((counter ushr (56 - i * 8)) and 0xFF).toByte() }
                val block = HkdfSha3.sha3_512(seed, counterBytes)
                counter++
                val toCopy = minOf(block.size, bytes.size - offset)
                System.arraycopy(block, 0, bytes, offset, toCopy)
                offset += toCopy
            }
        }
    }

    companion object {
        const val ALGORITHM_NAME = "ML-KEM-1024 + X25519 (HKDF-SHA3-512)"
        private const val DEFAULT_CONTEXT = "QVault-HybridKEM-Default-v1"
        private val DOMAIN_SALT = "QVault-HybridKEM-v1".toByteArray(StandardCharsets.UTF_8)
    }
}
