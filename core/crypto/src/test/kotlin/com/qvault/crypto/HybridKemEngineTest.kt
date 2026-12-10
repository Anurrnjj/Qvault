package com.qvault.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HybridKemEngineTest {
    private val engine = HybridKemEngine()

    @Test
    fun `encapsulate and decapsulate round trip produces identical 32-byte shared secret`() {
        engine.generateKeyPair().use { keyPair ->
            assertEquals(1568, keyPair.publicKey.mlKemPublicKey.size)
            assertEquals(32, keyPair.publicKey.x25519PublicKey.size)

            engine.encapsulate(keyPair.publicKey, "test-ctx").use { encap ->
                engine.decapsulate(
                    keyPair.privateKey,
                    keyPair.publicKey,
                    encap.ciphertext,
                    "test-ctx",
                ).use { recovered ->
                    assertTrue(encap.sharedSecret.constantTimeEquals(recovered))
                }
            }
        }
    }

    @Test
    fun `tampered ML-KEM ciphertext yields different shared secret`() {
        engine.generateKeyPair().use { keyPair ->
            engine.encapsulate(keyPair.publicKey, "ctx").use { encap ->
                val tamperedCt = encap.ciphertext.mlKemCiphertext.copyOf().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
                val tampered = encap.ciphertext.copy(mlKemCiphertext = tamperedCt)
                engine.decapsulate(keyPair.privateKey, keyPair.publicKey, tampered, "ctx").use { recovered ->
                    assertFalse(encap.sharedSecret.constantTimeEquals(recovered))
                }
            }
        }
    }

    @Test
    fun `deterministic recovery keypair derivation is reproducible`() {
        val seed = SecretBytes(ByteArray(32) { (it * 7 + 3).toByte() })
        try {
            engine.deriveDeterministicKeyPair(seed).use { kp1 ->
                engine.deriveDeterministicKeyPair(seed).use { kp2 ->
                    assertArrayEquals(kp1.publicKey.mlKemPublicKey, kp2.publicKey.mlKemPublicKey)
                    assertArrayEquals(kp1.publicKey.x25519PublicKey, kp2.publicKey.x25519PublicKey)
                }
            }
        } finally {
            seed.close()
        }
    }
}
