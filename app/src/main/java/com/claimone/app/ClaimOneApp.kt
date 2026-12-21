package com.claimone.app

import android.app.Application
import com.claimone.app.notifications.SmartDropWorker
import com.claimone.app.security.NativeVault

class ClaimOneApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { NativeVault.initialize(this) }
        SmartDropWorker.schedule(this)
    }
}
