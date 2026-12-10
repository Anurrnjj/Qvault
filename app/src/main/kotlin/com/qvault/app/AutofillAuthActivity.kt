package com.qvault.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.qvault.app.ui.screens.LockScreen
import com.qvault.app.ui.theme.QVaultTheme
import com.qvault.autofill.PendingCredentialSave
import com.qvault.autofill.QVaultAutofillService
import kotlinx.coroutines.launch

/**
 * FLAG_SECURE modal activity launched by Android AutofillService when QVault is locked,
 * either to unlock-and-autofill credentials or to unlock-and-save a newly detected password.
 */
class AutofillAuthActivity : FragmentActivity() {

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
        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_UNLOCK_AND_FILL

        if (session.isUnlocked()) {
            completeAfterUnlock(mode)
            return
        }

        setContent {
            QVaultTheme {
                LockScreen(
                    activity = this,
                    session = session,
                    subtitleOverride = if (mode == MODE_UNLOCK_AND_SAVE) {
                        "Unlock QVault to save detected password"
                    } else {
                        "Unlock QVault to autofill credentials"
                    },
                    onUnlocked = {
                        completeAfterUnlock(mode)
                    },
                )
            }
        }
    }

    private fun completeAfterUnlock(mode: String) {
        val session = (application as QVaultApplication).sessionManager
        lifecycleScope.launch {
            if (mode == MODE_UNLOCK_AND_SAVE) {
                val title = intent.getStringExtra(EXTRA_SAVE_TITLE) ?: "Saved Login"
                val username = intent.getStringExtra(EXTRA_SAVE_USERNAME).orEmpty()
                val password = intent.getStringExtra(EXTRA_SAVE_PASSWORD).orEmpty()
                if (password.isNotBlank()) {
                    session.saveOrUpdateCredential(
                        PendingCredentialSave(
                            title = title,
                            username = username,
                            password = password,
                            websiteUrl = intent.getStringExtra(EXTRA_SAVE_URL),
                            androidPackageName = intent.getStringExtra(EXTRA_SAVE_PACKAGE),
                        ),
                    )
                }
                setResult(Activity.RESULT_OK)
                finish()
                return@launch
            }

            // MODE_UNLOCK_AND_FILL
            val domain = intent.getStringExtra(QVaultAutofillService.EXTRA_DOMAIN)
            val pkg = intent.getStringExtra(QVaultAutofillService.EXTRA_PACKAGE)
            val usernameId = getParcelableExtraCompat(QVaultAutofillService.EXTRA_USERNAME_AUTOFILL_ID)
            val passwordId = getParcelableExtraCompat(QVaultAutofillService.EXTRA_PASSWORD_AUTOFILL_ID)

            val matches = session.findCredentials(domain = domain, packageName = pkg)
            val responseBuilder = FillResponse.Builder()
            var added = 0
            for (cred in matches) {
                val presentation = RemoteViews(packageName, com.qvault.autofill.R.layout.item_autofill_suggestion).apply {
                    setTextViewText(com.qvault.autofill.R.id.autofill_title, cred.title)
                    setTextViewText(com.qvault.autofill.R.id.autofill_subtitle, cred.username.ifBlank { cred.title })
                }
                @Suppress("DEPRECATION")
                val dsBuilder = Dataset.Builder(presentation)
                usernameId?.let { dsBuilder.setValue(it, AutofillValue.forText(cred.username)) }
                passwordId?.let { dsBuilder.setValue(it, AutofillValue.forText(cred.password)) }
                responseBuilder.addDataset(dsBuilder.build())
                added++
            }

            if (added > 0) {
                val reply = Intent().apply {
                    putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, responseBuilder.build())
                }
                setResult(Activity.RESULT_OK, reply)
            } else {
                setResult(Activity.RESULT_CANCELED)
            }
            finish()
        }
    }

    private fun getParcelableExtraCompat(key: String): AutofillId? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, AutofillId::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(key)
        }
    }

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_UNLOCK_AND_FILL = "unlock_and_fill"
        const val MODE_UNLOCK_AND_SAVE = "unlock_and_save"

        const val EXTRA_SAVE_TITLE = "save_title"
        const val EXTRA_SAVE_USERNAME = "save_username"
        const val EXTRA_SAVE_PASSWORD = "save_password"
        const val EXTRA_SAVE_URL = "save_url"
        const val EXTRA_SAVE_PACKAGE = "save_package"
    }
}
