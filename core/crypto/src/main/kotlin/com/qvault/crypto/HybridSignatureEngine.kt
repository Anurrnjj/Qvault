package com.qvault.crypto

import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.generators.MLDSAKeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.MLDSAKeyGenerationParameters
import org.bouncycastle.crypto.params.MLDSAParameters
import org.bouncycastle.crypto.params.MLDSAPrivateKeyParameters
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.crypto.signers.MLDSASigner
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

data class HybridSignPublicKey(
    val mlDsaPublicKey: ByteArray,   // 2592 bytes (ML-DSA-87)
    val ed25519PublicKey: ByteArray, // 32 bytes
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HybridSignPublicKey) return false
        return mlDsaPublicKey.contentEquals(other.mlDsaPublicKey) &&
            ed25519PublicKey.contentEquals(other.ed25519PublicKey)
    }

    override fun hashCode(): Int = 31 * mlDsaPublicKey.contentHashCode() + ed25519PublicKey.contentHashCode()
}

class HybridSignPrivateKey(
    val mlDsaPrivateKey: SecretBytes,
    val ed25519PrivateKey: SecretBytes,
) : AutoCloseable {
    override fun close() {
        mlDsaPrivateKey.close()
        ed25519PrivateKey.close()
    }
}

class HybridSignKeyPair(
    val publicKey: HybridSignPublicKey,
    val privateKey: HybridSignPrivateKey,
) : AutoCloseable {
    override fun close() = privateKey.close()
}

data class HybridSignature(
    val mlDsaSignature: ByteArray,   // 4627 bytes (ML-DSA-87)
    val ed25519Signature: ByteArray, // 64 bytes
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HybridSignature) return false
        return mlDsaSignature.contentEquals(other.mlDsaSignature) &&
            ed25519Signature.contentEquals(other.ed25519Signature)
    }

    override fun hashCode(): Int = 31 * mlDsaSignature.contentHashCode() + ed25519Signature.contentHashCode()
}

/**
 * Dual Hybrid Digital Signature engine combining:
 * - **ML-DSA-87** (NIST FIPS 204, Security Category 5)
 * - **Ed25519** (RFC 8032)
 *
 * Verification succeeds ONLY if **both** ML-DSA-87 and Ed25519 signatures verify cleanly.
 */
class HybridSignatureEngine(
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val dsaParams = MLDSAParameters.ml_dsa_87

    fun generateKeyPair(): HybridSignKeyPair {
        val mlDsaGen = MLDSAKeyPairGenerator().apply {
            init(MLDSAKeyGenerationParameters(secureRandom, dsaParams))
        }
        val mlDsaPair = mlDsaGen.generateKeyPair()
        val mlDsaPub = (mlDsaPair.public as MLDSAPublicKeyParameters).encoded
        val mlDsaPriv = (mlDsaPair.private as MLDSAPrivateKeyParameters).encoded

        val edGen = Ed25519KeyPairGenerator().apply {
            init(Ed25519KeyGenerationParameters(secureRandom))
        }
        val edPair = edGen.generateKeyPair()
        val edPub = (edPair.public as Ed25519PublicKeyParameters).encoded
        val edPriv = (edPair.private as Ed25519PrivateKeyParameters).encoded

        return HybridSignKeyPair(
            publicKey = HybridSignPublicKey(mlDsaPub, edPub),
            privateKey = HybridSignPrivateKey(SecretBytes(mlDsaPriv), SecretBytes(edPriv)),
        )
    }

    fun sign(
        message: ByteArray,
        privateKey: HybridSignPrivateKey,
        domain: String = DEFAULT_DOMAIN,
    ): HybridSignature {
        val digest = HkdfSha3.sha3_512(domain.toByteArray(StandardCharsets.UTF_8), message)

        val mlDsaSig = privateKey.mlDsaPrivateKey.useBytes { privBytes ->
            val signer = MLDSASigner()
            signer.init(true, MLDSAPrivateKeyParameters(dsaParams, privBytes))
            signer.update(digest, 0, digest.size)
            signer.generateSignature()
        }

        val edSig = privateKey.ed25519PrivateKey.useBytes { privBytes ->
            val signer = Ed25519Signer()
            signer.init(true, Ed25519PrivateKeyParameters(privBytes, 0))
            signer.update(digest, 0, digest.size)
            signer.generateSignature()
        }

        return HybridSignature(mlDsaSignature = mlDsaSig, ed25519Signature = edSig)
    }

    fun verify(
        message: ByteArray,
        signature: HybridSignature,
        publicKey: HybridSignPublicKey,
        domain: String = DEFAULT_DOMAIN,
    ): Boolean {
        return try {
            val digest = HkdfSha3.sha3_512(domain.toByteArray(StandardCharsets.UTF_8), message)

            val mlDsaVerifier = MLDSASigner()
            mlDsaVerifier.init(false, MLDSAPublicKeyParameters(dsaParams, publicKey.mlDsaPublicKey))
            mlDsaVerifier.update(digest, 0, digest.size)
            val mlDsaOk = mlDsaVerifier.verifySignature(signature.mlDsaSignature)

            val edVerifier = Ed25519Signer()
            edVerifier.init(false, Ed25519PublicKeyParameters(publicKey.ed25519PublicKey, 0))
            edVerifier.update(digest, 0, digest.size)
            val edOk = edVerifier.verifySignature(signature.ed25519Signature)

            mlDsaOk && edOk
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val ALGORITHM_NAME = "ML-DSA-87 + Ed25519 (SHA3-512)"
        private const val DEFAULT_DOMAIN = "QVault-HybridSign-v1"
    }
}
