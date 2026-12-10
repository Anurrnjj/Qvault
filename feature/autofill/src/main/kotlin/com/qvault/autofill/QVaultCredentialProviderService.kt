package com.qvault.autofill

import android.os.Build
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.CreateCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.provider.AuthenticationAction
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePasswordCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import com.qvault.database.DomainNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android 14+ (API 34+) Credential Manager Provider Service.
 * Surfaces QVault credentials in Android 14/15's unified Credential Manager bottom sheet
 * for both password retrieval (`onBeginGetCredentialRequest`) and saving (`onBeginCreateCredentialRequest`).
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class QVaultCredentialProviderService : CredentialProviderService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        val bridge = (applicationContext as? AutofillVaultBridgeProvider)?.autofillVaultBridge
        if (bridge == null) {
            callback.onError(GetCredentialUnknownException("QVault bridge unavailable"))
            return
        }

        val callingPkg = request.callingAppInfo?.packageName
        val origin = runCatching {
            request.callingAppInfo?.getOrigin(PRIVILEGED_ALLOWLIST_JSON)
        }.getOrNull()
        val domain = DomainNormalizer.normalize(origin)
        val isBrowser = AutofillFieldClassifier.isKnownBrowser(callingPkg)
        val effectivePkg = if (isBrowser) null else callingPkg

        val job = serviceScope.launch {
            try {
                val responseBuilder = BeginGetCredentialResponse.Builder()

                if (!bridge.isUnlocked()) {
                    val authPendingIntent = bridge.createCredentialProviderUnlockPendingIntent(
                        context = this@QVaultCredentialProviderService,
                        requestCode = 2001,
                    )
                    responseBuilder.addAuthenticationAction(
                        AuthenticationAction(
                            title = "Unlock QVault",
                            pendingIntent = authPendingIntent,
                        ),
                    )
                    callback.onResult(responseBuilder.build())
                    return@launch
                }

                val passwordOptions = request.beginGetCredentialOptions.filterIsInstance<BeginGetPasswordOption>()
                if (passwordOptions.isNotEmpty()) {
                    val credentials = bridge.findCredentials(domain = domain, packageName = effectivePkg)
                    passwordOptions.forEach { option ->
                        credentials.forEachIndexed { index, cred ->
                            val pendingIntent = bridge.createCredentialProviderGetPendingIntent(
                                context = this@QVaultCredentialProviderService,
                                credentialId = cred.id,
                                requestCode = 2100 + index,
                            )
                            val entry = PasswordCredentialEntry.Builder(
                                context = this@QVaultCredentialProviderService,
                                username = cred.username.ifBlank { cred.title },
                                pendingIntent = pendingIntent,
                                beginGetPasswordOption = option,
                            )
                                .setDisplayName(cred.title)
                                .build()
                            responseBuilder.addCredentialEntry(entry)
                        }
                    }
                }
                callback.onResult(responseBuilder.build())
            } catch (e: Exception) {
                callback.onError(GetCredentialUnknownException(e.message))
            }
        }

        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        val bridge = (applicationContext as? AutofillVaultBridgeProvider)?.autofillVaultBridge
        if (bridge == null) {
            callback.onError(CreateCredentialUnknownException("QVault bridge unavailable"))
            return
        }

        if (request is BeginCreatePasswordCredentialRequest) {
            val saveIntent = bridge.createCredentialProviderSavePendingIntent(
                context = this,
                requestCode = 2201,
            )
            val createEntry = CreateEntry.Builder(
                accountName = "QVault Post-Quantum Vault",
                pendingIntent = saveIntent,
            )
                .setDescription("Encrypt with AES-256-GCM + ML-KEM-1024")
                .build()
            val response = BeginCreateCredentialResponse.Builder()
                .addCreateEntry(createEntry)
                .build()
            callback.onResult(response)
        } else {
            callback.onResult(BeginCreateCredentialResponse())
        }
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        callback.onResult(null)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        // Empty allowlist safely returns null for non-privileged callers without throwing uncaught exceptions;
        // browser signing certificate hashes can be added here for privileged browser web-origin delegation.
        const val PRIVILEGED_ALLOWLIST_JSON = """{"apps":[]}"""
    }
}
