package com.qvault.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.credentials.CreatePasswordRequest
import androidx.credentials.CreatePasswordResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.PasswordCredential
import androidx.credentials.exceptions.CreateCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPasswordOption
import androidx.credentials.provider.PasswordCredentialEntry
import androidx.credentials.provider.PendingIntentHandler
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.qvault.app.ui.screens.LockScreen
import com.qvault.app.ui.theme.QVaultTheme
import com.qvault.autofill.AutofillFieldClassifier
import com.qvault.autofill.PendingCredentialSave
import com.qvault.database.DomainNormalizer
import kotlinx.coroutines.launch

/**
 * Android 14+ (API 34+) Credential Manager UI trampoline handling unlock, get, and save flows.
 */
@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
class CredentialProviderActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE,
        )
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        val session = (application as QVaultApplication).sessionManager
        val action = intent.getStringExtra(EXTRA_ACTION) ?: ACTION_UNLOCK

        if (session.isUnlocked()) {
            handleAction(action)
            return
        }

        setContent {
            QVaultTheme {
                LockScreen(
                    activity = this,
                    session = session,
                    subtitleOverride = "Unlock QVault for Credential Manager",
                    onUnlocked = { handleAction(action) },
                )
            }
        }
    }

    private fun handleAction(action: String) {
        val session = (application as QVaultApplication).sessionManager
        lifecycleScope.launch {
            when (action) {
                ACTION_GET -> {
                    val credId = intent.getStringExtra(EXTRA_CREDENTIAL_ID)
                    val cred = credId?.let { session.findCredentialById(it) }
                    val resultIntent = Intent()
                    if (cred != null) {
                        session.markCredentialUsed(cred.id)
                        val response = GetCredentialResponse(PasswordCredential(cred.username, cred.password))
                        PendingIntentHandler.setGetCredentialResponse(resultIntent, response)
                        setResult(Activity.RESULT_OK, resultIntent)
                    } else {
                        PendingIntentHandler.setGetCredentialException(
                            resultIntent,
                            GetCredentialCancellationException("Credential not found"),
                        )
                        setResult(Activity.RESULT_CANCELED, resultIntent)
                    }
                    finish()
                }

                ACTION_CREATE -> {
                    val createReq = PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent)
                    val pwdReq = createReq?.callingRequest as? CreatePasswordRequest
                    val resultIntent = Intent()
                    if (pwdReq != null) {
                        val callingPkg = createReq.callingAppInfo.packageName
                        val origin = runCatching {
                            createReq.callingAppInfo.getOrigin(
                                com.qvault.autofill.QVaultCredentialProviderService.PRIVILEGED_ALLOWLIST_JSON,
                            )
                        }.getOrNull()
                        val isBrowser = AutofillFieldClassifier.isKnownBrowser(callingPkg)
                        val domain = DomainNormalizer.normalize(origin)
                        session.saveOrUpdateCredential(
                            PendingCredentialSave(
                                title = domain ?: callingPkg,
                                username = pwdReq.id,
                                password = pwdReq.password,
                                websiteUrl = origin,
                                androidPackageName = if (isBrowser) null else callingPkg,
                            ),
                        )
                        PendingIntentHandler.setCreateCredentialResponse(resultIntent, CreatePasswordResponse())
                        setResult(Activity.RESULT_OK, resultIntent)
                    } else {
                        PendingIntentHandler.setCreateCredentialException(
                            resultIntent,
                            CreateCredentialCancellationException("Invalid save request"),
                        )
                        setResult(Activity.RESULT_CANCELED, resultIntent)
                    }
                    finish()
                }

                else -> {
                    // ACTION_UNLOCK: return matching password entries after unlocking
                    val beginReq = PendingIntentHandler.retrieveBeginGetCredentialRequest(intent)
                    val resultIntent = Intent()
                    if (beginReq != null) {
                        val callingPkg = beginReq.callingAppInfo?.packageName
                        val origin = runCatching {
                            beginReq.callingAppInfo?.getOrigin(
                                com.qvault.autofill.QVaultCredentialProviderService.PRIVILEGED_ALLOWLIST_JSON,
                            )
                        }.getOrNull()
                        val isBrowser = AutofillFieldClassifier.isKnownBrowser(callingPkg)
                        val domain = DomainNormalizer.normalize(origin)
                        val matches = session.findCredentials(
                            domain = domain,
                            packageName = if (isBrowser) null else callingPkg,
                        )
                        val builder = BeginGetCredentialResponse.Builder()
                        beginReq.beginGetCredentialOptions
                            .filterIsInstance<BeginGetPasswordOption>()
                            .forEach { option ->
                                matches.forEachIndexed { idx, cred ->
                                    val pi = session.createCredentialProviderGetPendingIntent(
                                        this@CredentialProviderActivity,
                                        cred.id,
                                        2300 + idx,
                                    )
                                    builder.addCredentialEntry(
                                        PasswordCredentialEntry.Builder(
                                            context = this@CredentialProviderActivity,
                                            username = cred.username.ifBlank { cred.title },
                                            pendingIntent = pi,
                                            beginGetPasswordOption = option,
                                        )
                                            .setDisplayName(cred.title)
                                            .build(),
                                    )
                                }
                            }
                        PendingIntentHandler.setBeginGetCredentialResponse(resultIntent, builder.build())
                        setResult(Activity.RESULT_OK, resultIntent)
                    } else {
                        setResult(Activity.RESULT_CANCELED)
                    }
                    finish()
                }
            }
        }
    }

    companion object {
        const val EXTRA_ACTION = "cred_action"
        const val EXTRA_CREDENTIAL_ID = "cred_id"
        const val ACTION_UNLOCK = "unlock"
        const val ACTION_GET = "get"
        const val ACTION_CREATE = "create"
    }
}
