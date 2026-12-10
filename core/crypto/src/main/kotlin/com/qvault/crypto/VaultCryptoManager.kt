package com.qvault.crypto

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64

/**
 * Persisted non-secret vault header stored outside SQLCipher so QVault can unlock
 * the hybrid Post-Quantum key hierarchy and derive `K_db` before opening the database.
 */
@Serializable
data class VaultHeader(
    val formatVersion: Int = 1,
    val argon2Config: Argon2Config = Argon2Config(),
    val argon2SaltB64: String,
    val mlKemPublicKeyB64: String,
    val x25519PublicKeyB64: String,
    val mlDsaPublicKeyB64: String,
    val ed25519PublicKeyB64: String,
    val encryptedPrivateKeysB64: String, // AES-256-GCM(KEK_master, serialized private keys)
    val vmkMlKemCiphertextB64: String,
    val vmkX25519EphemeralPubB64: String,
    val vmkWrappedB64: String,           // AES-256-GCM(HKDF(KEK_master || hybridSS), VMK)
    val recoveryPublicMlKemB64: String,
    val recoveryPublicX25519B64: String,
    val biometricWrappedKekB64: String? = null,
    val biometricIvB64: String? = null,
) {
    fun kemPublicKey(): HybridKemPublicKey = HybridKemPublicKey(
        mlKemPublicKey = b64Decode(mlKemPublicKeyB64),
        x25519PublicKey = b64Decode(x25519PublicKeyB64),
    )

    fun signPublicKey(): HybridSignPublicKey = HybridSignPublicKey(
        mlDsaPublicKey = b64Decode(mlDsaPublicKeyB64),
        ed25519PublicKey = b64Decode(ed25519PublicKeyB64),
    )

    fun recoveryKemPublicKey(): HybridKemPublicKey = HybridKemPublicKey(
        mlKemPublicKey = b64Decode(recoveryPublicMlKemB64),
        x25519PublicKey = b64Decode(recoveryPublicX25519B64),
    )

    fun argon2Salt(): ByteArray = b64Decode(argon2SaltB64)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        fun serialize(header: VaultHeader): String = json.encodeToString(header)
        fun deserialize(raw: String): VaultHeader = json.decodeFromString(raw)
    }
}

@Serializable
private data class SerializedPrivateKeys(
    val mlKemPrivateB64: String,
    val x25519PrivateB64: String,
    val mlDsaPrivateB64: String,
    val ed25519PrivateB64: String,
)

/**
 * Active in-memory unlocked vault keys. Closing this wipes every derived secret key.
 */
class UnlockedVaultKeys(
    val kekMaster: SecretBytes,
    val vaultMasterKey: SecretBytes,
    val dbKey: SecretBytes,
    val fieldKey: SecretBytes,
    val documentRootKey: SecretBytes,
    val kemKeyPair: HybridKemKeyPair,
    val signKeyPair: HybridSignKeyPair,
) : AutoCloseable {
    override fun close() {
        kekMaster.close()
        vaultMasterKey.close()
        dbKey.close()
        fieldKey.close()
        documentRootKey.close()
        kemKeyPair.close()
        signKeyPair.close()
    }
}

data class VaultInitializationResult(
    val header: VaultHeader,
    val unlockedKeys: UnlockedVaultKeys,
    val formattedRecoveryKey: String,
)

/**
 * Orchestrates QVault's Post-Quantum key hierarchy:
 * Master Password -> Argon2id -> KEK_master -> Unwraps ML-KEM-1024+X25519 & ML-DSA-87+Ed25519 private keys
 * -> Hybrid decapsulation + KEK_master mixed via HKDF-SHA3-512 -> Unwraps 256-bit VMK
 * -> Derives K_db (SQLCipher), K_field (per-row AEAD), K_doc_root (per-document DEK wrapping).
 */
class VaultCryptoManager(
    private val kdfEngine: KeyDerivationEngine = BouncyCastleArgon2Engine(),
    private val kemEngine: HybridKemEngine = HybridKemEngine(),
    private val signEngine: HybridSignatureEngine = HybridSignatureEngine(),
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun initializeVault(
        masterPassword: CharArray,
        argon2Config: Argon2Config = Argon2Config(),
    ): VaultInitializationResult {
        val salt = ByteArray(32).also { secureRandom.nextBytes(it) }
        val kekMaster = kdfEngine.deriveKey(masterPassword, salt, argon2Config)

        val kemKeyPair = kemEngine.generateKeyPair()
        val signKeyPair = signEngine.generateKeyPair()

        // Generate 256-bit Quantum Recovery Kit seed & deterministic hybrid KEM public key
        val recoverySeedBytes = ByteArray(32).also { secureRandom.nextBytes(it) }
        val recoverySeed = SecretBytes(recoverySeedBytes)
        val formattedRecoveryKey = RecoveryKitCodec.encode(recoverySeed)
        val recoveryPublicKey = kemEngine.deriveDeterministicKeyPair(recoverySeed).use { it.publicKey }
        recoverySeed.close()

        // Generate 256-bit Vault Master Key (VMK)
        val vmk = SecretBytes(ByteArray(32).also { secureRandom.nextBytes(it) })

        // Encapsulate hybrid secret using vault's ML-KEM-1024 + X25519 keypair
        val encap = kemEngine.encapsulate(kemKeyPair.publicKey, VMK_KEM_CONTEXT)
        val vmkWrapKey = deriveVmkWrapKey(kekMaster, encap.sharedSecret, salt)
        val wrappedVmk = try {
            vmk.useBytes { vmkBytes ->
                AesGcmCipher.encrypt(vmkWrapKey, vmkBytes, VMK_AAD)
            }
        } finally {
            vmkWrapKey.close()
            encap.close()
        }

        // Encrypt private keys under KEK_master
        val encryptedPrivKeys = encryptPrivateKeys(kekMaster, kemKeyPair.privateKey, signKeyPair.privateKey, salt)

        val header = VaultHeader(
            argon2Config = argon2Config,
            argon2SaltB64 = b64Encode(salt),
            mlKemPublicKeyB64 = b64Encode(kemKeyPair.publicKey.mlKemPublicKey),
            x25519PublicKeyB64 = b64Encode(kemKeyPair.publicKey.x25519PublicKey),
            mlDsaPublicKeyB64 = b64Encode(signKeyPair.publicKey.mlDsaPublicKey),
            ed25519PublicKeyB64 = b64Encode(signKeyPair.publicKey.ed25519PublicKey),
            encryptedPrivateKeysB64 = b64Encode(encryptedPrivKeys),
            vmkMlKemCiphertextB64 = b64Encode(encap.ciphertext.mlKemCiphertext),
            vmkX25519EphemeralPubB64 = b64Encode(encap.ciphertext.x25519EphemeralPub),
            vmkWrappedB64 = b64Encode(wrappedVmk),
            recoveryPublicMlKemB64 = b64Encode(recoveryPublicKey.mlKemPublicKey),
            recoveryPublicX25519B64 = b64Encode(recoveryPublicKey.x25519PublicKey),
        )

        val unlocked = buildUnlockedKeys(kekMaster, vmk, kemKeyPair, signKeyPair)
        return VaultInitializationResult(header, unlocked, formattedRecoveryKey)
    }

    fun unlockWithMasterPassword(
        header: VaultHeader,
        masterPassword: CharArray,
    ): UnlockedVaultKeys {
        val salt = header.argon2Salt()
        val kekMaster = kdfEngine.deriveKey(masterPassword, salt, header.argon2Config)
        return try {
            unlockWithKek(header, kekMaster)
        } catch (e: Exception) {
            kekMaster.close()
            throw e
        }
    }

    /**
     * Unlocks vault using a hardware-unwrapped KEK_master (from Android Keystore + BiometricPrompt).
     */
    fun unlockWithKek(
        header: VaultHeader,
        kekMaster: SecretBytes,
    ): UnlockedVaultKeys {
        val salt = header.argon2Salt()
        val (kemPriv, signPriv) = decryptPrivateKeys(kekMaster, b64Decode(header.encryptedPrivateKeysB64), salt)
        val kemKeyPair = HybridKemKeyPair(header.kemPublicKey(), kemPriv)
        val signKeyPair = HybridSignKeyPair(header.signPublicKey(), signPriv)

        val ciphertext = HybridKemCiphertext(
            mlKemCiphertext = b64Decode(header.vmkMlKemCiphertextB64),
            x25519EphemeralPub = b64Decode(header.vmkX25519EphemeralPubB64),
        )
        val sharedSecret = kemEngine.decapsulate(kemPriv, header.kemPublicKey(), ciphertext, VMK_KEM_CONTEXT)
        val vmkWrapKey = deriveVmkWrapKey(kekMaster, sharedSecret, salt)
        val vmkBytes = try {
            AesGcmCipher.decrypt(vmkWrapKey, b64Decode(header.vmkWrappedB64), VMK_AAD)
        } finally {
            sharedSecret.close()
            vmkWrapKey.close()
        }
        return buildUnlockedKeys(kekMaster, SecretBytes(vmkBytes), kemKeyPair, signKeyPair)
    }

    fun encryptField(fieldKey: SecretBytes, entryId: String, fieldName: String, plaintext: String): ByteArray {
        val aad = "$entryId:$fieldName".toByteArray(StandardCharsets.UTF_8)
        val plainBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
        return try {
            AesGcmCipher.encrypt(fieldKey, plainBytes, aad)
        } finally {
            SecretBytes.zeroize(plainBytes)
        }
    }

    fun decryptField(fieldKey: SecretBytes, entryId: String, fieldName: String, ciphertext: ByteArray): String {
        val aad = "$entryId:$fieldName".toByteArray(StandardCharsets.UTF_8)
        val plainBytes = AesGcmCipher.decrypt(fieldKey, ciphertext, aad)
        return try {
            String(plainBytes, StandardCharsets.UTF_8)
        } finally {
            SecretBytes.zeroize(plainBytes)
        }
    }

    private fun buildUnlockedKeys(
        kekMaster: SecretBytes,
        vmk: SecretBytes,
        kemKeyPair: HybridKemKeyPair,
        signKeyPair: HybridSignKeyPair,
    ): UnlockedVaultKeys {
        val dbKey = HkdfSha3.deriveSecret(vmk, SUBKEY_SALT, "QVault-Subkey-SQLCipher-v1", 32)
        val fieldKey = HkdfSha3.deriveSecret(vmk, SUBKEY_SALT, "QVault-Subkey-FieldAEAD-v1", 32)
        val docRootKey = HkdfSha3.deriveSecret(vmk, SUBKEY_SALT, "QVault-Subkey-DocRoot-v1", 32)
        return UnlockedVaultKeys(
            kekMaster = kekMaster,
            vaultMasterKey = vmk,
            dbKey = dbKey,
            fieldKey = fieldKey,
            documentRootKey = docRootKey,
            kemKeyPair = kemKeyPair,
            signKeyPair = signKeyPair,
        )
    }

    private fun deriveVmkWrapKey(kekMaster: SecretBytes, hybridSs: SecretBytes, salt: ByteArray): SecretBytes {
        val combined = ByteArray(kekMaster.size + hybridSs.size)
        return try {
            kekMaster.useBytes { k -> System.arraycopy(k, 0, combined, 0, k.size) }
            hybridSs.useBytes { s -> System.arraycopy(s, 0, combined, kekMaster.size, s.size) }
            SecretBytes(HkdfSha3.derive(combined, salt, VMK_WRAP_INFO, 32))
        } finally {
            SecretBytes.zeroize(combined)
        }
    }

    private fun encryptPrivateKeys(
        kekMaster: SecretBytes,
        kemPriv: HybridKemPrivateKey,
        signPriv: HybridSignPrivateKey,
        salt: ByteArray,
    ): ByteArray {
        val payload = SerializedPrivateKeys(
            mlKemPrivateB64 = kemPriv.mlKemPrivateKey.useBytes { b64Encode(it) },
            x25519PrivateB64 = kemPriv.x25519PrivateKey.useBytes { b64Encode(it) },
            mlDsaPrivateB64 = signPriv.mlDsaPrivateKey.useBytes { b64Encode(it) },
            ed25519PrivateB64 = signPriv.ed25519PrivateKey.useBytes { b64Encode(it) },
        )
        val serialized = json.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)
        return try {
            AesGcmCipher.encrypt(kekMaster, serialized, PRIV_KEYS_AAD + salt)
        } finally {
            SecretBytes.zeroize(serialized)
        }
    }

    private fun decryptPrivateKeys(
        kekMaster: SecretBytes,
        encrypted: ByteArray,
        salt: ByteArray,
    ): Pair<HybridKemPrivateKey, HybridSignPrivateKey> {
        val decrypted = try {
            AesGcmCipher.decrypt(kekMaster, encrypted, PRIV_KEYS_AAD + salt)
        } catch (e: GeneralSecurityException) {
            throw GeneralSecurityException("Invalid master password or corrupted vault header", e)
        }
        return try {
            val payload = json.decodeFromString<SerializedPrivateKeys>(String(decrypted, StandardCharsets.UTF_8))
            val kemPriv = HybridKemPrivateKey(
                mlKemPrivateKey = SecretBytes(b64Decode(payload.mlKemPrivateB64)),
                x25519PrivateKey = SecretBytes(b64Decode(payload.x25519PrivateB64)),
            )
            val signPriv = HybridSignPrivateKey(
                mlDsaPrivateKey = SecretBytes(b64Decode(payload.mlDsaPrivateB64)),
                ed25519PrivateKey = SecretBytes(b64Decode(payload.ed25519PrivateB64)),
            )
            kemPriv to signPriv
        } finally {
            SecretBytes.zeroize(decrypted)
        }
    }

    companion object {
        private const val VMK_KEM_CONTEXT = "QVault-VMK-Wrap-v1"
        private val VMK_AAD = "QVault-VMK-AEAD-v1".toByteArray(StandardCharsets.UTF_8)
        private val PRIV_KEYS_AAD = "QVault-PrivKeys-AEAD-v1".toByteArray(StandardCharsets.UTF_8)
        private val VMK_WRAP_INFO = "QVault-VMK-WrapKey-v1".toByteArray(StandardCharsets.UTF_8)
        private val SUBKEY_SALT = "QVault-SubkeySalt-v1".toByteArray(StandardCharsets.UTF_8)
    }
}

/**
 * Encodes and decodes 256-bit Quantum Recovery Keys in a Crockford-style readable Base32 format
 * with a 2-byte SHA3-512 checksum: `QV1-XXXX-XXXX-XXXX-XXXX-...`
 */
object RecoveryKitCodec {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // 32 chars, no O/0/I/1

    fun encode(seed32: SecretBytes): String {
        require(seed32.size == 32) { "Recovery seed must be 32 bytes" }
        val payload = ByteArray(34)
        seed32.useBytes { raw ->
            System.arraycopy(raw, 0, payload, 0, 32)
            val checksum = HkdfSha3.sha3_512(raw)
            payload[32] = checksum[0]
            payload[33] = checksum[1]
        }
        val encoded = toBase32(payload)
        SecretBytes.zeroize(payload)
        return "QV1-" + encoded.chunked(4).joinToString("-")
    }

    fun decode(formatted: String): SecretBytes {
        val cleaned = formatted.trim().uppercase()
            .removePrefix("QV1-")
            .replace("-", "")
            .replace(" ", "")
        val payload = fromBase32(cleaned)
        if (payload.size != 34) {
            SecretBytes.zeroize(payload)
            throw IllegalArgumentException("Invalid recovery key length")
        }
        val seed = payload.copyOfRange(0, 32)
        val expectedChecksum = HkdfSha3.sha3_512(seed)
        val valid = payload[32] == expectedChecksum[0] && payload[33] == expectedChecksum[1]
        SecretBytes.zeroize(payload)
        if (!valid) {
            SecretBytes.zeroize(seed)
            throw IllegalArgumentException("Invalid recovery key checksum")
        }
        return SecretBytes(seed)
    }

    private fun toBase32(bytes: ByteArray): String {
        val sb = StringBuilder((bytes.size * 8 + 4) / 5)
        var buffer = 0
        var bitsLeft = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bitsLeft += 8
            while (bitsLeft >= 5) {
                val index = (buffer ushr (bitsLeft - 5)) and 0x1F
                bitsLeft -= 5
                sb.append(ALPHABET[index])
            }
        }
        if (bitsLeft > 0) {
            val index = (buffer shl (5 - bitsLeft)) and 0x1F
            sb.append(ALPHABET[index])
        }
        return sb.toString()
    }

    private fun fromBase32(str: String): ByteArray {
        val out = ByteArray((str.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        var idx = 0
        for (ch in str) {
            val val5 = ALPHABET.indexOf(ch)
            require(val5 >= 0) { "Invalid character in recovery key: $ch" }
            buffer = (buffer shl 5) or val5
            bitsLeft += 5
            if (bitsLeft >= 8) {
                if (idx < out.size) {
                    out[idx++] = ((buffer ushr (bitsLeft - 8)) and 0xFF).toByte()
                }
                bitsLeft -= 8
            }
        }
        return out
    }
}

internal fun b64Encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
internal fun b64Decode(str: String): ByteArray = Base64.getDecoder().decode(str)
