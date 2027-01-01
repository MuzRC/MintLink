package com.muzrc.mintlink

import android.app.Application
import com.muzrc.mintlink.data.MintLinkPreferences
import com.muzrc.mintlink.shizuku.ShizukuBridge
import com.muzrc.mintlink.util.LocaleManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MintLinkApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        ShizukuBridge.init(applicationContext)
        val prefs = MintLinkPreferences(applicationContext)
        appScope.launch {
            val cfg = prefs.getConfigSnapshot()
            if (cfg.languageCode != LocaleManager.LANG_SYSTEM) {
                withContext(Dispatchers.Main) {
                    LocaleManager.applyLanguage(cfg.languageCode)
                }
            }
            if (cfg.shizukuEnabled) {
                ShizukuBridge.ensureRunningIfEnabled(applicationContext, cfg, forceManual = false)
            }
        }
    }
}
