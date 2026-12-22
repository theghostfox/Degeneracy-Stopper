package com.example.stopper

import android.app.Application
import com.example.stopper.safety.CrashGuard

class StopperApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { CrashGuard.get(this).install() }
    }
}
