package com.qvault.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

data class DecryptedCredential(
    val id: String,
    val title: String,
    val username: String,
    val password: String,
    val websiteUrl: String? = null,
    val normalizedDomain: String? = null,
    val androidPackageName: String? = null,
)

data class PendingCredentialSave(
    val title: String,
    val username: String,
    val password: String,
    val websiteUrl: String? = null,
    val androidPackageName: String? = null,
)

/**
 * Bridge provided by the Application class so AutofillService and CredentialProviderService
 * can securely query/save credentials and request biometric/master unlock without circular module dependencies.
 */
interface AutofillVaultBridge {
    fun isUnlocked(): Boolean

    suspend fun findCredentials(domain: String?, packageName: String?): List<DecryptedCredential>

    suspend fun saveOrUpdateCredential(credential: PendingCredentialSave): String

    suspend fun markCredentialUsed(id: String)

    fun createAutofillUnlockIntent(
        context: Context,
        domain: String?,
        packageName: String?,
    ): Intent

    fun createAutofillSaveIntent(
        context: Context,
        pendingSave: PendingCredentialSave,
    ): Intent

    fun createCredentialProviderUnlockPendingIntent(
        context: Context,
        requestCode: Int,
    ): PendingIntent

    fun createCredentialProviderGetPendingIntent(
        context: Context,
        credentialId: String,
        requestCode: Int,
    ): PendingIntent

    fun createCredentialProviderSavePendingIntent(
        context: Context,
        requestCode: Int,
    ): PendingIntent
}

interface AutofillVaultBridgeProvider {
    val autofillVaultBridge: AutofillVaultBridge
}
