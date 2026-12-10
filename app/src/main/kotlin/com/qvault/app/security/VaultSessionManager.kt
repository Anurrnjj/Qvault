package com.qvault.app.security

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.qvault.app.AutofillAuthActivity
import com.qvault.app.CredentialProviderActivity
import com.qvault.autofill.AutofillVaultBridge
import com.qvault.autofill.DecryptedCredential
import com.qvault.autofill.PendingCredentialSave
import com.qvault.autofill.QVaultAutofillService
import com.qvault.crypto.Argon2Config
import com.qvault.crypto.SecretBytes
import com.qvault.crypto.UnlockedVaultKeys
import com.qvault.crypto.VaultCryptoManager
import com.qvault.crypto.VaultHeader
import com.qvault.database.DomainNormalizer
import com.qvault.database.QVaultDatabase
import com.qvault.database.entity.DocumentEntity
import com.qvault.database.entity.PasswordEntryEntity
import com.qvault.scanner.SecureDocumentIngestor
import com.qvault.storage.BackupDocumentPayload
import com.qvault.storage.BackupDocumentRecord
import com.qvault.storage.BackupPasswordRecord
import com.qvault.storage.EncryptedBlobStore
import com.qvault.storage.QuantumBackupManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher

enum class VaultLockState {
    UNINITIALIZED,
    LOCKED,
    UNLOCKED,
}

data class AutoLockOption(val label: String, val timeoutMs: Long)

/**
 * Central security session manager holding active post-quantum keys and SQLCipher database
 * exclusively while the vault is unlocked. Zeroizes every key on lock, timeout, or screen off.
 */
class VaultSessionManager(
    private val context: Context,
) : AutofillVaultBridge {

    private val argon2Engine = AndroidArgon2Engine()
    val cryptoManager = VaultCryptoManager(kdfEngine = argon2Engine)
    val backupManager = QuantumBackupManager(kdfEngine = argon2Engine)
    val biometricKeystore = BiometricKeystoreManager(context)
    val clipboard = SecureClipboardManager(context)
    val blobStore = EncryptedBlobStore(File(context.filesDir, "vault_blobs"))
    val documentIngestor = SecureDocumentIngestor(context)

    private val headerFile = File(context.filesDir, "vault_header.qvh")
    private val prefs = context.getSharedPreferences("qvault_settings", Context.MODE_PRIVATE)

    @Volatile
    private var activeKeys: UnlockedVaultKeys? = null

    @Volatile
    private var activeDb: QVaultDatabase? = null

    @Volatile
    private var backgroundTimestampMs: Long? = null

    private val _lockState = MutableStateFlow(
        if (headerFile.exists()) VaultLockState.LOCKED else VaultLockState.UNINITIALIZED,
    )
    val lockState: StateFlow<VaultLockState> = _lockState.asStateFlow()

    private val _failedAttempts = MutableStateFlow(0)
    val failedAttempts: StateFlow<Int> = _failedAttempts.asStateFlow()

    fun getAutoLockTimeoutMs(): Long = prefs.getLong(KEY_AUTOLOCK_MS, 60_000L)

    fun setAutoLockTimeoutMs(timeoutMs: Long) {
        prefs.edit().putLong(KEY_AUTOLOCK_MS, timeoutMs).apply()
    }

    fun isBiometricEnabled(): Boolean {
        val header = readHeaderOrNull() ?: return false
        return header.biometricWrappedKekB64 != null && header.biometricIvB64 != null
    }

    fun readHeaderOrNull(): VaultHeader? {
        if (!headerFile.exists()) return null
        return runCatching { VaultHeader.deserialize(headerFile.readText(Charsets.UTF_8)) }.getOrNull()
    }

    suspend fun initializeNewVault(masterPassword: CharArray): String = withContext(Dispatchers.IO) {
        val init = cryptoManager.initializeVault(masterPassword, Argon2Config())
        SecretBytes.zeroize(masterPassword)

        headerFile.writeText(VaultHeader.serialize(init.header), Charsets.UTF_8)
        synchronized(this@VaultSessionManager) {
            closeSessionLocked()
            activeKeys = init.unlockedKeys
            activeDb = QVaultDatabase.open(context, init.unlockedKeys.dbKey)
        }
        _failedAttempts.value = 0
        _lockState.value = VaultLockState.UNLOCKED
        init.formattedRecoveryKey
    }

    suspend fun unlockWithMasterPassword(masterPassword: CharArray): Boolean = withContext(Dispatchers.IO) {
        val header = readHeaderOrNull() ?: return@withContext false
        return@withContext try {
            val unlocked = cryptoManager.unlockWithMasterPassword(header, masterPassword)
            synchronized(this@VaultSessionManager) {
                closeSessionLocked()
                activeKeys = unlocked
                activeDb = QVaultDatabase.open(context, unlocked.dbKey)
            }
            _failedAttempts.value = 0
            _lockState.value = VaultLockState.UNLOCKED
            true
        } catch (_: Exception) {
            _failedAttempts.value = _failedAttempts.value + 1
            false
        } finally {
            SecretBytes.zeroize(masterPassword)
        }
    }

    fun prepareBiometricUnlockCipher(): Cipher? {
        val header = readHeaderOrNull() ?: return null
        val ivB64 = header.biometricIvB64 ?: return null
        return runCatching {
            biometricKeystore.createDecryptCipher(Base64.getDecoder().decode(ivB64))
        }.getOrNull()
    }

    suspend fun unlockWithBiometricCipher(authedCipher: Cipher): Boolean = withContext(Dispatchers.IO) {
        val header = readHeaderOrNull() ?: return@withContext false
        val wrappedB64 = header.biometricWrappedKekB64 ?: return@withContext false
        return@withContext try {
            val kekBytes = authedCipher.doFinal(Base64.getDecoder().decode(wrappedB64))
            val kekSecret = SecretBytes(kekBytes)
            val unlocked = cryptoManager.unlockWithKek(header, kekSecret)
            synchronized(this@VaultSessionManager) {
                closeSessionLocked()
                activeKeys = unlocked
                activeDb = QVaultDatabase.open(context, unlocked.dbKey)
            }
            _failedAttempts.value = 0
            _lockState.value = VaultLockState.UNLOCKED
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun enableBiometricsWithCipher(authedEncryptCipher: Cipher): Boolean = withContext(Dispatchers.IO) {
        val keys = activeKeys ?: return@withContext false
        val header = readHeaderOrNull() ?: return@withContext false
        val wrapped = keys.kekMaster.useBytes { authedEncryptCipher.doFinal(it) }
        val updated = header.copy(
            biometricWrappedKekB64 = Base64.getEncoder().encodeToString(wrapped),
            biometricIvB64 = Base64.getEncoder().encodeToString(authedEncryptCipher.iv),
        )
        headerFile.writeText(VaultHeader.serialize(updated), Charsets.UTF_8)
        true
    }

    suspend fun disableBiometrics() = withContext(Dispatchers.IO) {
        val header = readHeaderOrNull() ?: return@withContext
        val updated = header.copy(biometricWrappedKekB64 = null, biometricIvB64 = null)
        headerFile.writeText(VaultHeader.serialize(updated), Charsets.UTF_8)
        biometricKeystore.deleteKey()
    }

    fun onAppBackgrounded() {
        backgroundTimestampMs = System.currentTimeMillis()
        if (getAutoLockTimeoutMs() == 0L) {
            lockVault()
        }
    }

    fun onAppForegrounded() {
        val bg = backgroundTimestampMs ?: return
        backgroundTimestampMs = null
        val elapsed = System.currentTimeMillis() - bg
        val timeout = getAutoLockTimeoutMs()
        if (timeout >= 0L && elapsed >= timeout && isUnlocked()) {
            lockVault()
        }
    }

    fun lockVault() {
        synchronized(this) {
            closeSessionLocked()
        }
        clipboard.clearClipboardNow()
        _lockState.value = if (headerFile.exists()) VaultLockState.LOCKED else VaultLockState.UNINITIALIZED
    }

    private fun closeSessionLocked() {
        activeDb?.close()
        activeDb = null
        activeKeys?.close()
        activeKeys = null
    }

    // ---- Password CRUD ----

    fun observePasswords(query: String = ""): Flow<List<PasswordEntryEntity>> {
        val db = activeDb ?: return emptyFlow()
        return if (query.isBlank()) db.passwordDao().observeAll() else db.passwordDao().search(query)
    }

    fun decryptPassword(entry: PasswordEntryEntity): String {
        val keys = activeKeys ?: error("Vault locked")
        return cryptoManager.decryptField(keys.fieldKey, entry.id, "password", entry.encryptedPassword)
    }

    fun decryptNotes(entry: PasswordEntryEntity): String {
        val keys = activeKeys ?: error("Vault locked")
        val enc = entry.encryptedNotes ?: return ""
        return cryptoManager.decryptField(keys.fieldKey, entry.id, "notes", enc)
    }

    suspend fun savePassword(
        id: String? = null,
        title: String,
        username: String,
        password: String,
        websiteUrl: String?,
        androidPackageName: String?,
        notes: String?,
        category: String = "General",
        isFavorite: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault locked")
        val keys = activeKeys ?: error("Vault locked")
        val entryId = id ?: UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val existing = id?.let { db.passwordDao().getById(it) }

        val entity = PasswordEntryEntity(
            id = entryId,
            title = title.trim().ifBlank { DomainNormalizer.normalize(websiteUrl) ?: "Untitled" },
            username = username.trim(),
            encryptedPassword = cryptoManager.encryptField(keys.fieldKey, entryId, "password", password),
            websiteUrl = websiteUrl?.trim()?.takeIf { it.isNotBlank() },
            normalizedDomain = DomainNormalizer.normalize(websiteUrl),
            androidPackageName = androidPackageName?.trim()?.takeIf { it.isNotBlank() },
            encryptedNotes = notes?.takeIf { it.isNotBlank() }?.let {
                cryptoManager.encryptField(keys.fieldKey, entryId, "notes", it)
            },
            category = category,
            isFavorite = isFavorite,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            lastUsedAt = existing?.lastUsedAt,
        )
        db.passwordDao().upsert(entity)
        entryId
    }

    suspend fun deletePassword(id: String) = withContext(Dispatchers.IO) {
        activeDb?.passwordDao()?.deleteById(id)
    }

    // ---- Document CRUD & Scanning ----

    fun observeDocuments(query: String = ""): Flow<List<DocumentEntity>> {
        val db = activeDb ?: return emptyFlow()
        return if (query.isBlank()) db.documentDao().observeAll() else db.documentDao().search(query)
    }

    suspend fun ingestScannedDocument(
        result: GmsDocumentScanningResult,
        title: String,
        category: String,
        tags: String,
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault locked")
        val keys = activeKeys ?: error("Vault locked")
        val entity = documentIngestor.ingestScannedResult(
            result = result,
            title = title,
            category = category,
            tags = tags,
            documentRootKey = keys.documentRootKey,
            blobStore = blobStore,
        )
        db.documentDao().upsert(entity)
        entity
    }

    suspend fun ingestImportedDocument(
        uri: Uri,
        title: String,
        category: String,
        tags: String,
    ): DocumentEntity = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault locked")
        val keys = activeKeys ?: error("Vault locked")
        val entity = documentIngestor.ingestImportedUri(
            uri = uri,
            title = title,
            category = category,
            tags = tags,
            documentRootKey = keys.documentRootKey,
            blobStore = blobStore,
        )
        db.documentDao().upsert(entity)
        entity
    }

    suspend fun readDecryptedDocumentBytes(doc: DocumentEntity): ByteArray = withContext(Dispatchers.IO) {
        val keys = activeKeys ?: error("Vault locked")
        blobStore.readDecryptedBytes(keys.documentRootKey, doc.blobFileName, doc.wrappedDek)
    }

    suspend fun readDecryptedThumbnailBytes(doc: DocumentEntity): ByteArray? = withContext(Dispatchers.IO) {
        val keys = activeKeys ?: return@withContext null
        val thumbName = doc.thumbnailBlobName ?: return@withContext null
        val thumbDek = doc.wrappedThumbnailDek ?: return@withContext null
        runCatching { blobStore.readDecryptedBytes(keys.documentRootKey, thumbName, thumbDek) }.getOrNull()
    }

    suspend fun deleteDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        activeDb?.documentDao()?.deleteById(doc.id)
        blobStore.secureDelete(doc.blobFileName)
        doc.thumbnailBlobName?.let { blobStore.secureDelete(it) }
    }

    // ---- Quantum Portable Backup & Restore ----

    suspend fun exportQuantumBackup(
        output: OutputStream,
        backupPassphrase: CharArray,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault locked")
        val keys = activeKeys ?: error("Vault locked")
        val header = readHeaderOrNull() ?: error("Missing vault header")

        val passwordRecords = db.passwordDao().getAll().map { entity ->
            BackupPasswordRecord(
                id = entity.id,
                title = entity.title,
                username = entity.username,
                password = decryptPassword(entity),
                websiteUrl = entity.websiteUrl,
                normalizedDomain = entity.normalizedDomain,
                androidPackageName = entity.androidPackageName,
                notes = entity.encryptedNotes?.let { decryptNotes(entity) },
                category = entity.category,
                isFavorite = entity.isFavorite,
                createdAt = entity.createdAt,
                updatedAt = entity.updatedAt,
            )
        }

        val docPayloads = db.documentDao().getAll().map { doc ->
            val rawBytes = blobStore.readDecryptedBytes(keys.documentRootKey, doc.blobFileName, doc.wrappedDek)
            val thumbBytes = readDecryptedThumbnailBytes(doc)
            val ext = if (doc.mimeType == "application/pdf") "pdf" else "bin"
            BackupDocumentPayload(
                record = BackupDocumentRecord(
                    id = doc.id,
                    title = doc.title,
                    category = doc.category,
                    mimeType = doc.mimeType,
                    pageCount = doc.pageCount,
                    fileSizeBytes = doc.fileSizeBytes,
                    ocrText = doc.ocrText,
                    tags = doc.tags,
                    payloadEntryName = "docs/${doc.id}.$ext",
                    thumbnailEntryName = if (thumbBytes != null) "thumbs/${doc.id}.jpg" else null,
                    createdAt = doc.createdAt,
                    updatedAt = doc.updatedAt,
                ),
                documentBytes = rawBytes,
                thumbnailBytes = thumbBytes,
            )
        }

        try {
            val exportedHeader = backupManager.exportBackup(
                output = output,
                backupPassphrase = backupPassphrase,
                passwords = passwordRecords,
                documents = docPayloads,
                deviceKemPublicKey = keys.kemKeyPair.publicKey,
                recoveryKemPublicKey = header.recoveryKemPublicKey(),
                vaultSignKeyPair = keys.signKeyPair,
            )
            exportedHeader.passwordCount to exportedHeader.documentCount
        } finally {
            SecretBytes.zeroize(backupPassphrase)
            docPayloads.forEach {
                SecretBytes.zeroize(it.documentBytes)
                SecretBytes.zeroize(it.thumbnailBytes)
            }
        }
    }

    suspend fun importQuantumBackup(
        input: InputStream,
        backupPassphrase: CharArray,
        recoveryKeyOrNull: String?,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val db = activeDb ?: error("Vault locked")
        val keys = activeKeys ?: error("Vault locked")

        val restored = try {
            if (!recoveryKeyOrNull.isNullOrBlank()) {
                backupManager.restoreWithRecoveryKit(input, backupPassphrase, recoveryKeyOrNull)
            } else {
                backupManager.restoreWithDeviceKey(
                    input = input,
                    backupPassphrase = backupPassphrase,
                    deviceKemKeyPair = keys.kemKeyPair,
                    expectedSignerPublicKey = null,
                )
            }
        } finally {
            SecretBytes.zeroize(backupPassphrase)
        }

        for (pwd in restored.manifest.passwords) {
            savePassword(
                id = pwd.id,
                title = pwd.title,
                username = pwd.username,
                password = pwd.password,
                websiteUrl = pwd.websiteUrl,
                androidPackageName = pwd.androidPackageName,
                notes = pwd.notes,
                category = pwd.category,
                isFavorite = pwd.isFavorite,
            )
        }

        for (doc in restored.manifest.documents) {
            val docBytes = restored.files[doc.payloadEntryName] ?: continue
            val blobRes = blobStore.writeEncryptedBytes(keys.documentRootKey, docBytes, doc.id)
            var thumbBlob: String? = null
            var thumbDek: ByteArray? = null
            doc.thumbnailEntryName?.let { tName ->
                restored.files[tName]?.let { tBytes ->
                    val tRes = blobStore.writeEncryptedBytes(keys.documentRootKey, tBytes, "${doc.id}_thumb")
                    thumbBlob = tRes.blobFileName
                    thumbDek = tRes.wrappedDek
                    SecretBytes.zeroize(tBytes)
                }
            }
            SecretBytes.zeroize(docBytes)

            db.documentDao().upsert(
                DocumentEntity(
                    id = doc.id,
                    title = doc.title,
                    category = doc.category,
                    mimeType = doc.mimeType,
                    pageCount = doc.pageCount,
                    fileSizeBytes = blobRes.plaintextSizeBytes,
                    blobFileName = blobRes.blobFileName,
                    thumbnailBlobName = thumbBlob,
                    wrappedDek = blobRes.wrappedDek,
                    wrappedThumbnailDek = thumbDek,
                    ocrText = doc.ocrText,
                    tags = doc.tags,
                    createdAt = doc.createdAt,
                    updatedAt = doc.updatedAt,
                ),
            )
        }

        restored.manifest.passwords.size to restored.manifest.documents.size
    }

    // ---- AutofillVaultBridge ----

    override fun isUnlocked(): Boolean = activeKeys != null && activeDb != null

    override suspend fun findCredentials(domain: String?, packageName: String?): List<DecryptedCredential> =
        withContext(Dispatchers.IO) {
            val db = activeDb ?: return@withContext emptyList()
            val matches = db.passwordDao().findForAutofill(domain, packageName)
            matches.map { entity ->
                DecryptedCredential(
                    id = entity.id,
                    title = entity.title,
                    username = entity.username,
                    password = decryptPassword(entity),
                    websiteUrl = entity.websiteUrl,
                    normalizedDomain = entity.normalizedDomain,
                    androidPackageName = entity.androidPackageName,
                )
            }
        }

    suspend fun findCredentialById(id: String): DecryptedCredential? = withContext(Dispatchers.IO) {
        val db = activeDb ?: return@withContext null
        val entity = db.passwordDao().getById(id) ?: return@withContext null
        DecryptedCredential(
            id = entity.id,
            title = entity.title,
            username = entity.username,
            password = decryptPassword(entity),
            websiteUrl = entity.websiteUrl,
            normalizedDomain = entity.normalizedDomain,
            androidPackageName = entity.androidPackageName,
        )
    }

    override suspend fun saveOrUpdateCredential(credential: PendingCredentialSave): String =
        withContext(Dispatchers.IO) {
            val db = activeDb ?: error("Vault locked")
            val normalized = DomainNormalizer.normalize(credential.websiteUrl)
            val existing = db.passwordDao().findExistingCredential(
                username = credential.username,
                domain = normalized,
                packageName = credential.androidPackageName,
            )
            savePassword(
                id = existing?.id,
                title = existing?.title ?: credential.title,
                username = credential.username,
                password = credential.password,
                websiteUrl = credential.websiteUrl ?: existing?.websiteUrl,
                androidPackageName = credential.androidPackageName ?: existing?.androidPackageName,
                notes = existing?.let { decryptNotes(it) },
                category = existing?.category ?: "Autofill",
                isFavorite = existing?.isFavorite ?: false,
            )
        }

    override suspend fun markCredentialUsed(id: String): Unit = withContext(Dispatchers.IO) {
        activeDb?.passwordDao()?.markUsed(id)
    }

    override fun createAutofillUnlockIntent(
        context: Context,
        domain: String?,
        packageName: String?,
    ): Intent = Intent(context, AutofillAuthActivity::class.java).apply {
        putExtra(AutofillAuthActivity.EXTRA_MODE, AutofillAuthActivity.MODE_UNLOCK_AND_FILL)
        putExtra(QVaultAutofillService.EXTRA_DOMAIN, domain)
        putExtra(QVaultAutofillService.EXTRA_PACKAGE, packageName)
    }

    override fun createAutofillSaveIntent(
        context: Context,
        pendingSave: PendingCredentialSave,
    ): Intent = Intent(context, AutofillAuthActivity::class.java).apply {
        putExtra(AutofillAuthActivity.EXTRA_MODE, AutofillAuthActivity.MODE_UNLOCK_AND_SAVE)
        putExtra(AutofillAuthActivity.EXTRA_SAVE_TITLE, pendingSave.title)
        putExtra(AutofillAuthActivity.EXTRA_SAVE_USERNAME, pendingSave.username)
        putExtra(AutofillAuthActivity.EXTRA_SAVE_PASSWORD, pendingSave.password)
        putExtra(AutofillAuthActivity.EXTRA_SAVE_URL, pendingSave.websiteUrl)
        putExtra(AutofillAuthActivity.EXTRA_SAVE_PACKAGE, pendingSave.androidPackageName)
    }

    override fun createCredentialProviderUnlockPendingIntent(
        context: Context,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, CredentialProviderActivity::class.java).apply {
            putExtra(CredentialProviderActivity.EXTRA_ACTION, CredentialProviderActivity.ACTION_UNLOCK)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getActivity(context, requestCode, intent, flags)
    }

    override fun createCredentialProviderGetPendingIntent(
        context: Context,
        credentialId: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, CredentialProviderActivity::class.java).apply {
            putExtra(CredentialProviderActivity.EXTRA_ACTION, CredentialProviderActivity.ACTION_GET)
            putExtra(CredentialProviderActivity.EXTRA_CREDENTIAL_ID, credentialId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getActivity(context, requestCode, intent, flags)
    }

    override fun createCredentialProviderSavePendingIntent(
        context: Context,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, CredentialProviderActivity::class.java).apply {
            putExtra(CredentialProviderActivity.EXTRA_ACTION, CredentialProviderActivity.ACTION_CREATE)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getActivity(context, requestCode, intent, flags)
    }

    companion object {
        private const val KEY_AUTOLOCK_MS = "auto_lock_timeout_ms"

        val AUTO_LOCK_OPTIONS = listOf(
            AutoLockOption("Immediately", 0L),
            AutoLockOption("1 minute", 60_000L),
            AutoLockOption("5 minutes", 300_000L),
            AutoLockOption("15 minutes", 900_000L),
        )
    }
}
