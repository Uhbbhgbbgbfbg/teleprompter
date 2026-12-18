package com.teleprompter.pro

import android.app.Application
import android.content.Context
import com.teleprompter.pro.data.AppDb
import com.teleprompter.pro.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class TpApp : Application() {
    lateinit var db: AppDb
        private set
    lateinit var settings: SettingsStore
        private set

    /** Ekran kapanırken bile tamamlanması gereken yazmalar için. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        db = AppDb.create(this)
        settings = SettingsStore(this)
    }
}

val Context.app: TpApp get() = applicationContext as TpApp
