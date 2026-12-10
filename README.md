# QVault — Post-Quantum Android Password Manager & Encrypted Document Vault

**QVault** (`com.qvault.app`) is a 100% offline, local-first Android application (Kotlin + Jetpack Compose, `minSdk 26` / `targetSdk 35`) for securely storing passwords and scanned documents with NIST-standardized Post-Quantum Cryptography.

## Security Architecture

- **Symmetric Vault Encryption**: AES-256-GCM (discrete AEAD with row-ID AAD + 64 KiB streaming chunks with chunk-index & final-chunk AAD).
- **Key Derivation**: Argon2id (`64 MiB`, `t=3`, `p=4`, 32-byte salt) via native C `argon2kt` (with Android 15 16 KB page support).
- **Post-Quantum Key Encapsulation (FIPS 203)**: Hybrid **ML-KEM-1024 + X25519** combined via transcript-bound **HKDF-SHA3-512**.
- **Post-Quantum Digital Signatures (FIPS 204)**: Dual hybrid **ML-DSA-87 + Ed25519** signatures on `.qvault` portable backups, verified strictly before decryption.
- **Encrypted Database**: Room + **SQLCipher 4** (AES-256 + HMAC-SHA512), opened only while unlocked using HKDF-derived `K_db`.
- **Hardware Biometrics**: Android Keystore AES-256-GCM (**StrongBox HSM** preferred, automatic TEE fallback).
- **OS-Level Hardening**: `android.permission.INTERNET` intentionally omitted, `FLAG_SECURE` on all activities, `android:allowBackup="false"`, zeroization of key buffers on lock/screen-off, 30-second clipboard auto-clear with `EXTRA_IS_SENSITIVE`.

## Modules

| Module | Description |
| :--- | :--- |
| `:core:crypto` | Pure-JVM post-quantum crypto engine (`HybridKemEngine`, `HybridSignatureEngine`, `AesGcmCipher`, `VaultCryptoManager`, `RecoveryKitCodec`, `PasswordGenerator`) |
| `:core:database` | Room + SQLCipher 4 entities, DAOs, and eTLD+1 `DomainNormalizer` |
| `:core:storage` | Chunked AES-256-GCM `EncryptedBlobStore` (`.qblob`) & dual-slot hybrid PQC `QuantumBackupManager` (`.qvault`) |
| `:feature:autofill` | `QVaultAutofillService` (API 26+ auto-detect/save/fill), `AssistStructureParser`, and `QVaultCredentialProviderService` (API 34+) |
| `:feature:scanner` | ML Kit Document Scanner (`SCANNER_MODE_FULL`), bundled offline ML Kit OCR, and zero-leak `SecureDocumentIngestor` |
| `:app` | Jetpack Compose Material 3 UI, `VaultSessionManager`, `BiometricKeystoreManager`, `AutofillAuthActivity`, `CredentialProviderActivity` |

## Building & Testing

1. Open this folder in **Android Studio** (or install **JDK 17+** and **Android SDK Platform 35**).
2. Run unit tests (crypto, backup tamper detection, domain normalization, autofill classifier):
   ```powershell
   gradle :core:crypto:test :core:storage:test :core:database:testDebugUnitTest :feature:autofill:testDebugUnitTest
   ```
3. Build the debug APK:
   ```powershell
   gradle :app:assembleDebug
   ```
