package com.qvault.crypto

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridSignatureEngineTest {
    private val engine = HybridSignatureEngine()

    @Test
    fun `ML-DSA-87 plus Ed25519 hybrid signature verifies valid message and rejects tampering`() {
        val message = "QVault Quantum Backup Digest".toByteArray()
        engine.generateKeyPair().use { keyPair ->
            val signature = engine.sign(message, keyPair.privateKey)
            assertTrue(engine.verify(message, signature, keyPair.publicKey))

            // Tamper with message
            assertFalse(engine.verify("Tampered message".toByteArray(), signature, keyPair.publicKey))

            // Tamper with ML-DSA-87 signature only
            val badMlDsa = signature.copy(
                mlDsaSignature = signature.mlDsaSignature.copyOf().also { it[10] = (it[10].toInt() xor 0x01).toByte() },
            )
            assertFalse(engine.verify(message, badMlDsa, keyPair.publicKey))

            // Tamper with Ed25519 signature only
            val badEd = signature.copy(
                ed25519Signature = signature.ed25519Signature.copyOf().also { it[0] = (it[0].toInt() xor 0x01).toByte() },
            )
            assertFalse(engine.verify(message, badEd, keyPair.publicKey))
        }
    }
}
