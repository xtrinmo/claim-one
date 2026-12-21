package com.freevault.app

import android.app.Application
import com.freevault.app.notifications.SmartDropWorker
import com.freevault.app.security.NativeVault

class FreeVaultApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { NativeVault.initialize(this) }
        SmartDropWorker.schedule(this)
    }
}
