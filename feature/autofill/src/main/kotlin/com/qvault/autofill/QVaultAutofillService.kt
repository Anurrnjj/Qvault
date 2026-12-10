package com.qvault.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * QVault Android Autofill Service (API 26+).
 *
 * Automatically detects login & signup screens across apps and mobile browsers:
 * - Prompts to autofill matching credentials (requiring biometric/master unlock if vault is locked).
 * - Attaches [SaveInfo] so Android automatically detects submitted new/updated passwords and offers
 *   the native "Save to QVault?" prompt.
 */
class QVaultAutofillService : AutofillService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        val bridge = (applicationContext as? AutofillVaultBridgeProvider)?.autofillVaultBridge
        if (bridge == null) {
            callback.onSuccess(null)
            return
        }

        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }

        val form = AssistStructureParser.parse(structure)
        // Never autofill or prompt on our own package or non-login screens
        if (!form.hasFillableFields || form.packageName == packageName) {
            callback.onSuccess(null)
            return
        }
        // In browsers, require a verified webDomain so credentials cannot leak across tabs/sites
        if (form.isBrowser && form.normalizedDomain == null) {
            callback.onSuccess(null)
            return
        }

        val job = serviceScope.launch {
            try {
                val responseBuilder = FillResponse.Builder()
                val saveInfo = buildSaveInfo(form)
                if (saveInfo != null) {
                    responseBuilder.setSaveInfo(saveInfo)
                }

                if (!bridge.isUnlocked()) {
                    // Vault locked: show single unlock prompt; unlocking returns decrypted datasets
                    val authIntent = bridge.createAutofillUnlockIntent(
                        context = this@QVaultAutofillService,
                        domain = form.normalizedDomain,
                        packageName = form.effectivePackageForMatching,
                    ).apply {
                        putExtra(EXTRA_USERNAME_AUTOFILL_ID, form.usernameId)
                        putExtra(EXTRA_PASSWORD_AUTOFILL_ID, form.passwordId)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                    val sender = PendingIntent.getActivity(
                        this@QVaultAutofillService,
                        1001,
                        authIntent,
                        flags,
                    ).intentSender

                    val ids = listOfNotNull(form.usernameId, form.passwordId).toTypedArray()
                    val presentation = buildPresentation(
                        title = "Unlock QVault",
                        subtitle = "Authenticate for ${form.displayOrigin}",
                    )
                    responseBuilder.setAuthentication(ids, sender, presentation)
                    callback.onSuccess(responseBuilder.build())
                    return@launch
                }

                val matches = bridge.findCredentials(
                    domain = form.normalizedDomain,
                    packageName = form.effectivePackageForMatching,
                )

                for (cred in matches) {
                    val dataset = buildDataset(cred, form.usernameId, form.passwordId)
                    if (dataset != null) {
                        responseBuilder.addDataset(dataset)
                    }
                }

                // Return response even when matches is empty if SaveInfo is present, so Android can detect & save new logins!
                if (matches.isNotEmpty() || saveInfo != null) {
                    callback.onSuccess(responseBuilder.build())
                } else {
                    callback.onSuccess(null)
                }
            } catch (e: Exception) {
                callback.onFailure(e.message ?: "QVault autofill error")
            }
        }

        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val bridge = (applicationContext as? AutofillVaultBridgeProvider)?.autofillVaultBridge
        if (bridge == null) {
            callback.onFailure("QVault bridge unavailable")
            return
        }

        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onFailure("No form data to save")
            return
        }

        val form = AssistStructureParser.parse(structure)
        val password = form.passwordValue?.takeIf { it.isNotBlank() }
        if (password == null) {
            callback.onFailure("No password detected")
            return
        }

        val pending = PendingCredentialSave(
            title = form.normalizedDomain ?: form.pageTitle?.take(48) ?: form.packageName ?: "Saved Login",
            username = form.usernameValue.orEmpty(),
            password = password,
            websiteUrl = form.webDomain?.let { "${form.webScheme ?: "https"}://$it" },
            androidPackageName = form.effectivePackageForMatching,
        )

        if (!bridge.isUnlocked()) {
            // Launch unlock-and-save activity so user can authenticate and commit the detected password safely
            val saveIntent = bridge.createAutofillSaveIntent(this, pending).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_IMMUTABLE else 0
                val sender = PendingIntent.getActivity(this, 1002, saveIntent, flags).intentSender
                callback.onSuccess(sender)
            } else {
                startActivity(saveIntent)
                callback.onSuccess()
            }
            return
        }

        serviceScope.launch {
            try {
                bridge.saveOrUpdateCredential(pending)
                callback.onSuccess()
            } catch (e: Exception) {
                callback.onFailure(e.message ?: "Failed to save credential to QVault")
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildSaveInfo(form: ParsedAutofillForm): SaveInfo? {
        val passwordId = form.passwordId ?: return null
        val requiredIds = arrayOf(passwordId)
        val saveTypes = if (form.usernameId != null) {
            SaveInfo.SAVE_DATA_TYPE_PASSWORD or SaveInfo.SAVE_DATA_TYPE_USERNAME
        } else {
            SaveInfo.SAVE_DATA_TYPE_PASSWORD
        }
        val builder = SaveInfo.Builder(saveTypes, requiredIds)
            .setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
        form.usernameId?.let { builder.setOptionalIds(arrayOf(it)) }
        return builder.build()
    }

    private fun buildDataset(
        credential: DecryptedCredential,
        usernameId: AutofillId?,
        passwordId: AutofillId?,
    ): Dataset? {
        if (usernameId == null && passwordId == null) return null
        val presentation = buildPresentation(
            title = credential.title,
            subtitle = credential.username.ifBlank { credential.normalizedDomain ?: "QVault" },
        )
        @Suppress("DEPRECATION")
        val builder = Dataset.Builder(presentation)
        usernameId?.let { builder.setValue(it, AutofillValue.forText(credential.username)) }
        passwordId?.let { builder.setValue(it, AutofillValue.forText(credential.password)) }
        return builder.build()
    }

    private fun buildPresentation(title: String, subtitle: String): RemoteViews {
        return RemoteViews(packageName, R.layout.item_autofill_suggestion).apply {
            setTextViewText(R.id.autofill_title, title)
            setTextViewText(R.id.autofill_subtitle, subtitle)
        }
    }

    companion object {
        const val EXTRA_USERNAME_AUTOFILL_ID = "com.qvault.autofill.EXTRA_USERNAME_ID"
        const val EXTRA_PASSWORD_AUTOFILL_ID = "com.qvault.autofill.EXTRA_PASSWORD_ID"
        const val EXTRA_DOMAIN = "com.qvault.autofill.EXTRA_DOMAIN"
        const val EXTRA_PACKAGE = "com.qvault.autofill.EXTRA_PACKAGE"
    }
}
