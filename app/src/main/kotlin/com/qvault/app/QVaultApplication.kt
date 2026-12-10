package com.qvault.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.qvault.app.security.VaultSessionManager
import com.qvault.autofill.AutofillVaultBridge
import com.qvault.autofill.AutofillVaultBridgeProvider

class QVaultApplication : Application(), AutofillVaultBridgeProvider {

    lateinit var sessionManager: VaultSessionManager
        private set

    override val autofillVaultBridge: AutofillVaultBridge
        get() = sessionManager

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                sessionManager.lockVault()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        sessionManager = VaultSessionManager(this)

        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    sessionManager.onAppBackgrounded()
                }

                override fun onStart(owner: LifecycleOwner) {
                    sessionManager.onAppForegrounded()
                }
            },
        )

        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }
}
