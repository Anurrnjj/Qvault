package com.qvault.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.GeneralSecurityException

class VaultCryptoManagerTest {
    private val fastTestConfig = Argon2Config(memoryKiB = 1024, iterations = 1, parallelism = 1)

    @Test
    fun `initialize and unlock vault with master password derives consistent subkeys`() {
        val manager = VaultCryptoManager()
        val init = manager.initializeVault("Correct-Horse-Battery-Staple!99".toCharArray(), fastTestConfig)

        val serializedHeader = VaultHeader.serialize(init.header)
        val restoredHeader = VaultHeader.deserialize(serializedHeader)

        val unlocked = manager.unlockWithMasterPassword(restoredHeader, "Correct-Horse-Battery-Staple!99".toCharArray())
        try {
            assertTrue(init.unlockedKeys.vaultMasterKey.constantTimeEquals(unlocked.vaultMasterKey))
            assertTrue(init.unlockedKeys.dbKey.constantTimeEquals(unlocked.dbKey))
            assertTrue(init.unlockedKeys.fieldKey.constantTimeEquals(unlocked.fieldKey))
            assertTrue(init.unlockedKeys.documentRootKey.constantTimeEquals(unlocked.documentRootKey))

            val encField = manager.encryptField(unlocked.fieldKey, "row-1", "password", "P@ssw0rd!")
            assertEquals("P@ssw0rd!", manager.decryptField(unlocked.fieldKey, "row-1", "password", encField))

            // Recovery kit round-trip
            RecoveryKitCodec.decode(init.formattedRecoveryKey).use { decodedSeed ->
                assertEquals(32, decodedSeed.size)
            }
        } finally {
            init.unlockedKeys.close()
            unlocked.close()
        }

        // Wrong password must fail
        assertThrows(GeneralSecurityException::class.java) {
            manager.unlockWithMasterPassword(restoredHeader, "Wrong-Password!".toCharArray())
        }
    }
}
